# syntax=docker/dockerfile:1.4

# ========== 第一阶段：构建前端应用 ==========
FROM --platform=$BUILDPLATFORM node:22-alpine AS node-builder

RUN apk add --no-cache git

# 克隆 Vue 仓库并构建
ARG VUE_REPO=https://github.com/shuaichi/FortuneBoot-Ui.git
ARG VUE_BRANCH=master
ARG VUE_COMMIT=latest
RUN echo "Building FortuneBoot-Ui (${VUE_BRANCH} @ ${VUE_COMMIT})" \
    && git clone --branch ${VUE_BRANCH} --depth 1 ${VUE_REPO} /app/ui

WORKDIR /app/ui
RUN corepack enable && corepack prepare pnpm@10 --activate
RUN pnpm install --force
RUN pnpm build

# ========== 第二阶段：构建 Native Image ==========
FROM ghcr.io/graalvm/native-image-community:25-ol8 AS builder

# 安装 gzip 工具，以便后续能正常解压
RUN microdnf install -y gzip tar && microdnf clean all

# 手动安装 Maven (避开 microdnf)
WORKDIR /opt
RUN curl -fsSL https://archive.apache.org/dist/maven/maven-3/3.9.9/binaries/apache-maven-3.9.9-bin.tar.gz | tar xzf -
ENV PATH="/opt/apache-maven-3.9.9/bin:${PATH}"

WORKDIR /app
COPY . .

# 将前端构建产物复制到 Spring Boot 静态资源目录
COPY --from=node-builder /app/ui/dist/ /app/fortuneboot-starter/src/main/resources/static/

# 先构建父模块，以便生成所有依赖
RUN mvn clean install -Dmaven.test.skip=true

# 设置环境变量，让 GraalVM 采用最大兼容指令集编译
ENV NATIVE_IMAGE_OPTIONS="-march=compatibility"

# 构建特定的模块（fortuneboot-starter）
RUN mvn package -Pnative -Dmaven.test.skip=true -pl fortuneboot-starter

# ========== 导出阶段：供 --target export 导出 Native 二进制 ==========
FROM scratch AS export
COPY --from=builder /app/fortuneboot-starter/target/fortuneboot-starter /fortuneboot-starter

# ========== 第三阶段：运行时镜像 ==========
FROM debian:13-slim

# 【工程约束 / 防误报】：
# 运行时镜像承载 GraalVM Native Image 原生二进制，不含 JVM 与 keytool；
# 因此必须通过 apt-get 安装 openssl（启动期在空卷幂等生成 ECDSA P-256 X.509 v3 SAN 自签 PEM 证书与计算 DER SHA-256 指纹）
# 与 qrencode（在容器标准输出渲染 fortuneboot-pin:// 终端配对二维码），并创建非特权运行账号 fortuneboot(10001:10001)。
RUN groupadd -r -g 10001 fortuneboot \
    && useradd -r -u 10001 -g fortuneboot -d /app -s /usr/sbin/nologin fortuneboot \
    && mkdir -p /data /app \
    && chown -R 10001:10001 /data /app \
    && apt-get update && apt-get install -y --no-install-recommends tzdata ca-certificates util-linux openssl qrencode \
    && ln -snf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime \
    && echo "Asia/Shanghai" > /etc/timezone \
    && rm -rf /var/lib/apt/lists/*

# M0-S2 标准时区（与 application-basic.yml 中 ${SERVER_TIMEZONE:Asia/Shanghai} 1:1 映射）与 M0-S8 默认 8443 自签 TLS 环境变量
ENV TZ=Asia/Shanghai
ENV SERVER_TIMEZONE=Asia/Shanghai
ENV TLS_ENABLED=true
ENV SERVER_PORT=8443

WORKDIR /app

# 从构建阶段复制生成的 native image 文件与特权降级启动脚本
COPY --from=builder --chmod=755 /app/fortuneboot-starter/target/fortuneboot-starter /app/fortuneboot-starter
COPY --chmod=755 docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh

# 默认 SQLite 模式，零配置开箱即用（TLS 私钥落于 /data/tls，与 FILE_BASE_DIR=/data/fortuneboot 严格物理隔离）
ENV DB_TYPE=sqlite
ENV DB_PATH=/data/fortuneboot.db
ENV FILE_BASE_DIR=/data/fortuneboot

# 声明数据卷，确保容器重启数据与自签 TLS 证书指纹恒定不丢失
VOLUME ["/data"]

EXPOSE 8443 8080

# 【工程约束 / 防误报】：
# 容器通过 docker-entrypoint.sh 在启动瞬间自动完成 /data/tls 0600 私钥强校验（或空卷首次生成）及存量 /data 数据卷属主迁移后，
# 立即通过 `exec setpriv --reuid=10001 --regid=10001` 降权为非 root 用户运行服务进程；
# 严禁删去 entrypoint 直接静态写死 `USER 10001`，否则会导致所有从旧版升级的自托管用户挂载卷读写失败！
ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
CMD ["./fortuneboot-starter"]
