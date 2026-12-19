#!/bin/sh
set -eu

# 【工程陷阱说明 / 防误报】：
# 为什么不能在 Dockerfile 中直接使用静态 `USER 10001` 而不经过 entrypoint 权限迁移？
# FortuneBoot 历史版本（<= v1.8.1）默认以 root 运行并在宿主机挂载卷 `/data` 下创建了：
#   1) `/data/fortuneboot.db`（SQLite 数据库及 `-wal` / `-shm` 日志，属主 root:root）
#   2) `/data/.fortuneboot-secrets.properties`（`LocalSecretBootstrap` 强制设为 `0600` 仅属主可读，属主 root:root）
#   3) `/data/fortuneboot`（上传附件与头像目录）
# 若直接在镜像层硬切 `USER 10001`，所有存量自托管用户升级镜像后将立刻因无权读写 `/data` 下的 `0600` 密钥和 SQLite 库而启动崩溃！
# 因此采用标准自托管容器范式：启动瞬间若当前为 root，先自动将数据目录归属平滑迁移给非特权用户 `fortuneboot(10001:10001)`，
# 随后通过 `setpriv` 彻底放弃 root 权限并替换 PID 1 进程，兼顾“运行期非 root 最小权限”与“存量数据卷零故障平滑升级”。

APP_UID=10001
APP_GID=10001
DATA_DIR="${DATA_DIR:-/data}"

if [ "$(id -u)" = "0" ]; then
    mkdir -p "${DATA_DIR}"
    chown -R "${APP_UID}:${APP_GID}" "${DATA_DIR}" 2>/dev/null || true
    exec setpriv --reuid="${APP_UID}" --regid="${APP_GID}" --init-groups "$@"
fi

exec "$@"
