#!/bin/sh
set -eu

# 【工程约束 / 防误报】：
# 1. 为什么不能在 Dockerfile 中直接使用静态 `USER 10001` 而不经过 entrypoint 权限迁移？
#    FortuneBoot 历史版本（<= v1.8.1）默认以 root 运行并在宿主机挂载卷 `/data` 下创建了：
#      - `/data/fortuneboot.db`（SQLite 数据库及 `-wal` / `-shm` 日志，属主 root:root）
#      - `/data/.fortuneboot-secrets.properties`（`LocalSecretBootstrap` 强制设为 `0600` 仅属主可读，属主 root:root）
#      - `/data/fortuneboot`（上传附件与头像目录）
#    若直接在镜像层硬切 `USER 10001`，存量自托管用户升级镜像后将因无权读写 `/data` 下的 `0600` 密钥和 SQLite 库而启动崩溃。
#    因此启动瞬间若当前为 root，先校验/生成 TLS 证书并平滑迁移 `/data` 归属至 `fortuneboot(10001:10001)`，
#    随后通过 `exec setpriv` 彻底放弃 root 权限替换 PID 1 进程。
# 2. M0-S8 零域名开箱自签 TLS 8443 与 `0600` 私钥强门禁：
#    - TLS 证书目录默认落于 `${DATA_DIR}/tls`，与附件静态目录 `FILE_BASE_DIR`（默认 `/data/fortuneboot`）严格物理隔离；
#    - 若启动前 `${TLS_KEY_FILE}` 已存在且权限含任何 group/other 位（如 `0644`），严禁静默修复或放行，必须立即报 FATAL 并 `exit 1`；
#    - 导出的 `SERVER_SSL_CERTIFICATE` 与 `SERVER_SSL_CERTIFICATE_PRIVATE_KEY` 必须携带 `file:` 前缀，
#      防止 Spring `ServletWebServerApplicationContext` 将前导 `/` 路径误解析为 Web `ServletContextResource` 导致启动失败。

APP_UID=10001
APP_GID=10001
DATA_DIR="${DATA_DIR:-/data}"
FILE_BASE_DIR="${FILE_BASE_DIR:-${DATA_DIR}/fortuneboot}"

# 1. 时区同步（与 M0-S2 application-basic.yml 中 ${SERVER_TIMEZONE:Asia/Shanghai} 对齐）
SERVER_TIMEZONE="${SERVER_TIMEZONE:-${TZ:-Asia/Shanghai}}"
TZ="${SERVER_TIMEZONE}"
export SERVER_TIMEZONE TZ

# 兼容 Linux coreutils `stat -c '%a'` 与 BSD/macOS `stat -f '%Lp'` 读取八进制权限位
get_file_octal_mode() {
    target_path="$1"
    if mode_val="$(stat -c '%a' "${target_path}" 2>/dev/null)"; then
        printf '%s' "${mode_val}"
        return 0
    fi
    if mode_val="$(stat -f '%Lp' "${target_path}" 2>/dev/null)"; then
        printf '%s' "${mode_val}"
        return 0
    fi
    return 1
}

# 去重追加 X.509 SAN 条目
SAN_LIST=""
append_san() {
    san_item="$1"
    if [ -z "${san_item}" ]; then
        return 0
    fi
    case ",${SAN_LIST}," in
        *,"${san_item}",*)
            ;;
        *)
            if [ -z "${SAN_LIST}" ]; then
                SAN_LIST="${san_item}"
            else
                SAN_LIST="${SAN_LIST},${san_item}"
            fi
            ;;
    esac
}

# 2. M0-S8 默认 8443 自签 TLS 引导（默认开启，仅当显式设置 TLS_ENABLED=false 时跳过）
TLS_ENABLED="${TLS_ENABLED:-true}"
case "${TLS_ENABLED}" in
    false|FALSE|False)
        TLS_ACTIVE=false
        ;;
    *)
        TLS_ACTIVE=true
        ;;
esac

if [ "${TLS_ACTIVE}" = "true" ]; then
    SERVER_PORT="${SERVER_PORT:-8443}"
    TLS_DIR="${TLS_DIR:-${DATA_DIR}/tls}"
    TLS_CERT_FILE="${TLS_CERT_FILE:-${TLS_DIR}/server.crt}"
    TLS_KEY_FILE="${TLS_KEY_FILE:-${TLS_DIR}/server.key}"

    # 2.1 已有私钥权限前置门禁（满足 G-M0-04 反例：遇到 0644 等不安全权限必须立即判败阻断，严禁自动改权放行）
    if [ -e "${TLS_KEY_FILE}" ] || [ -L "${TLS_KEY_FILE}" ]; then
        if [ -L "${TLS_KEY_FILE}" ] || [ ! -f "${TLS_KEY_FILE}" ]; then
            echo "[TLS-PIN-AUDIT] FATAL: TLS private key ${TLS_KEY_FILE} must be a regular file, not a symlink or directory" >&2
            exit 1
        fi
        if ! KEY_MODE="$(get_file_octal_mode "${TLS_KEY_FILE}")"; then
            echo "[TLS-PIN-AUDIT] FATAL: Unable to inspect permissions on ${TLS_KEY_FILE}" >&2
            exit 1
        fi
        case "${KEY_MODE}" in
            600|0600|400|0400)
                ;;
            *)
                echo "[TLS-PIN-AUDIT] FATAL: Insecure TLS private key permissions (${KEY_MODE}) on ${TLS_KEY_FILE}; must be 0600" >&2
                exit 1
                ;;
        esac
    fi

    # 2.2 空卷首次幂等生成自签 ECDSA P-256 X.509 v3 SAN 证书；单边缺失硬报错阻断
    if [ ! -e "${TLS_CERT_FILE}" ] && [ ! -L "${TLS_CERT_FILE}" ] && [ ! -e "${TLS_KEY_FILE}" ]; then
        mkdir -p "${TLS_DIR}"
        chmod 0700 "${TLS_DIR}"

        append_san "DNS:localhost"

        CURRENT_HOST="$(hostname 2>/dev/null || uname -n 2>/dev/null || true)"
        CURRENT_HOST="$(printf '%s' "${CURRENT_HOST}" | tr -d ' \t\r\n')"
        if [ -n "${CURRENT_HOST}" ] && [ "${CURRENT_HOST}" != "localhost" ]; then
            if printf '%s' "${CURRENT_HOST}" | grep -Eq '^[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?$'; then
                append_san "DNS:${CURRENT_HOST}"
            fi
        fi

        append_san "IP:127.0.0.1"
        append_san "IP:::1"

        # 自动探测本机所有非空 IPv4 / IPv6 地址（含局域网 RFC1918 与 Tailscale 100.64.0.0/10，无报错回退）
        DETECTED_IPS=""
        if HOST_I_OUT="$(hostname -I 2>/dev/null)"; then
            DETECTED_IPS="${DETECTED_IPS} ${HOST_I_OUT}"
        fi
        if command -v ip >/dev/null 2>&1; then
            IP_ADDR_OUT="$(ip -o addr show 2>/dev/null | tr -s ' \t' ' ' | cut -d ' ' -f 4 || true)"
            if [ -n "${IP_ADDR_OUT}" ]; then
                DETECTED_IPS="${DETECTED_IPS} ${IP_ADDR_OUT}"
            fi
        fi

        for raw_addr in ${DETECTED_IPS}; do
            clean_addr="${raw_addr%%/*}"
            clean_addr="${clean_addr%%%*}"
            if [ -n "${clean_addr}" ]; then
                if printf '%s' "${clean_addr}" | grep -Eq '^[0-9]{1,3}(\.[0-9]{1,3}){3}$'; then
                    append_san "IP:${clean_addr}"
                elif printf '%s' "${clean_addr}" | grep -Eq '^[0-9a-fA-F:]+$' && printf '%s' "${clean_addr}" | grep -q ':'; then
                    append_san "IP:${clean_addr}"
                fi
            fi
        done

        # 支持运维附加自定义 SAN（如 TLS_EXTRA_SANS="IP:192.168.1.10,DNS:nas.local"）
        if [ -n "${TLS_EXTRA_SANS:-}" ]; then
            OLD_IFS="${IFS}"
            IFS=','
            for extra_raw in ${TLS_EXTRA_SANS}; do
                extra_trimmed="$(printf '%s' "${extra_raw}" | sed 's/^[[:space:]]*//;s/[[:space:]]*$//')"
                if [ -n "${extra_trimmed}" ]; then
                    append_san "${extra_trimmed}"
                fi
            done
            IFS="${OLD_IFS}"
        fi

        mkdir -p "$(dirname "${TLS_CERT_FILE}")" "$(dirname "${TLS_KEY_FILE}")"
        if ! OPENSSL_ERR="$(
            umask 077
            openssl req -x509 \
                -newkey ec \
                -pkeyopt ec_paramgen_curve:prime256v1 \
                -sha256 \
                -days 3650 \
                -nodes \
                -subj "/CN=FortuneBoot Self-Hosted TLS" \
                -addext "basicConstraints=critical,CA:FALSE" \
                -addext "keyUsage=critical,digitalSignature,keyEncipherment" \
                -addext "extendedKeyUsage=serverAuth" \
                -addext "subjectAltName=${SAN_LIST}" \
                -keyout "${TLS_KEY_FILE}" \
                -out "${TLS_CERT_FILE}" 2>&1
        )"; then
            echo "[TLS-PIN-AUDIT] FATAL: Failed to generate self-signed TLS certificate: ${OPENSSL_ERR}" >&2
            exit 1
        fi
        chmod 0600 "${TLS_KEY_FILE}"
        chmod 0644 "${TLS_CERT_FILE}"
    elif [ ! -f "${TLS_CERT_FILE}" ] || [ ! -f "${TLS_KEY_FILE}" ]; then
        echo "[TLS-PIN-AUDIT] FATAL: Incomplete TLS certificate/key pair (cert=${TLS_CERT_FILE}, key=${TLS_KEY_FILE})" >&2
        exit 1
    fi

    # 2.3 物理目录隔离复核（禁止私钥落入 FILE_BASE_DIR 静态/上传附件目录）与最终 0600 复核
    REAL_CERT_DIR="$(cd "$(dirname "${TLS_CERT_FILE}")" && pwd -P)"
    REAL_KEY_DIR="$(cd "$(dirname "${TLS_KEY_FILE}")" && pwd -P)"
    REAL_CERT_FILE="${REAL_CERT_DIR}/$(basename "${TLS_CERT_FILE}")"
    REAL_KEY_FILE="${REAL_KEY_DIR}/$(basename "${TLS_KEY_FILE}")"

    if [ -d "${FILE_BASE_DIR}" ]; then
        REAL_FILE_BASE_DIR="$(cd "${FILE_BASE_DIR}" && pwd -P)"
    else
        case "${FILE_BASE_DIR}" in
            /*) REAL_FILE_BASE_DIR="${FILE_BASE_DIR%/}" ;;
            *)  REAL_FILE_BASE_DIR="$(pwd -P)/${FILE_BASE_DIR%/}" ;;
        esac
    fi
    case "${REAL_KEY_FILE}" in
        "${REAL_FILE_BASE_DIR}"|"${REAL_FILE_BASE_DIR}"/*)
            echo "[TLS-PIN-AUDIT] FATAL: TLS private key ${REAL_KEY_FILE} must not reside inside FILE_BASE_DIR ${REAL_FILE_BASE_DIR}" >&2
            exit 1
            ;;
    esac

    FINAL_KEY_MODE="$(get_file_octal_mode "${REAL_KEY_FILE}")"
    case "${FINAL_KEY_MODE}" in
        600|0600|400|0400)
            ;;
        *)
            echo "[TLS-PIN-AUDIT] FATAL: Insecure TLS private key permissions (${FINAL_KEY_MODE}) on ${REAL_KEY_FILE}; must be 0600" >&2
            exit 1
            ;;
    esac

    # 2.4 计算完整 64 位 SHA-256(cert.der) 指纹、末尾 8 位只读视觉核对码 TLS-OOB-8 与 fortuneboot-pin:// 配对二维码
    RAW_CERT_DGST="$(openssl x509 -in "${REAL_CERT_FILE}" -outform DER | openssl dgst -sha256)"
    CERT_FP_SHA256="$(printf '%s' "${RAW_CERT_DGST##*=}" | tr 'A-F' 'a-f' | tr -d ' \t\r\n')"
    if [ "${#CERT_FP_SHA256}" -ne 64 ] || ! printf '%s' "${CERT_FP_SHA256}" | grep -Eq '^[0-9a-f]{64}$'; then
        echo "[TLS-PIN-AUDIT] FATAL: Invalid 64-hex SHA-256(cert.der) fingerprint '${CERT_FP_SHA256}'" >&2
        exit 1
    fi
    TLS_OOB_8="$(printf '%s' "${CERT_FP_SHA256}" | cut -c 57-64)"
    PAIRING_URI="fortuneboot-pin://pair?fp=${CERT_FP_SHA256}&port=${SERVER_PORT}"

    echo "[TLS-PIN-AUDIT] ================================================================"
    echo "[TLS-PIN-AUDIT] Zero-Domain Self-Signed TLS Active on port ${SERVER_PORT}"
    echo "[TLS-PIN-AUDIT] SHA-256(cert.der) : ${CERT_FP_SHA256}"
    echo "[TLS-PIN-AUDIT] TLS-OOB-8         : ${TLS_OOB_8} (仅供粘贴完整64位指纹后只读视觉核对，客户端拒绝仅凭8位短码授信)"
    echo "[TLS-PIN-AUDIT] PAIRING_URI       : ${PAIRING_URI}"
    if command -v qrencode >/dev/null 2>&1; then
        echo "[TLS-PIN-AUDIT] Terminal Pairing QR Code:"
        qrencode -t ANSIUTF8 -m 2 "${PAIRING_URI}" || echo "[TLS-PIN-AUDIT] WARN: qrencode terminal output skipped"
    fi
    echo "[TLS-PIN-AUDIT] ================================================================"

    # 必须携带 file: 资源前缀，防止 Spring ServletWebServerApplicationContext 将前导 / 解析为 ServletContextResource
    FORTUNEBOOT_TLS_CERT_SHA256="${CERT_FP_SHA256}"
    SERVER_SSL_ENABLED=true
    SERVER_SSL_CERTIFICATE="file:${REAL_CERT_FILE}"
    SERVER_SSL_CERTIFICATE_PRIVATE_KEY="file:${REAL_KEY_FILE}"
    export SERVER_PORT SERVER_SSL_ENABLED SERVER_SSL_CERTIFICATE SERVER_SSL_CERTIFICATE_PRIVATE_KEY FORTUNEBOOT_TLS_CERT_SHA256
fi

# 3. 特权平滑移交与降权运行（root -> fortuneboot 10001:10001）
if [ "$(id -u)" = "0" ]; then
    mkdir -p "${DATA_DIR}"
    chown -R "${APP_UID}:${APP_GID}" "${DATA_DIR}" 2>/dev/null || true
    if [ "${TLS_ACTIVE}" = "true" ]; then
        chown "${APP_UID}:${APP_GID}" "${TLS_DIR}" "${REAL_CERT_FILE}" "${REAL_KEY_FILE}"
        chmod 0700 "${TLS_DIR}"
        chmod 0600 "${REAL_KEY_FILE}"
        chmod 0644 "${REAL_CERT_FILE}"
    fi
    exec setpriv --reuid="${APP_UID}" --regid="${APP_GID}" --init-groups "$@"
fi

exec "$@"
