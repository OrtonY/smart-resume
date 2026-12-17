# 多阶段构建：同时支持 x86_64（默认）与 arm64 两个变体
# - 两个变体的构建步骤、非 root 用户、健康检查、ENTRYPOINT 完全一致，仅基础镜像不同。
# - docker-compose 通过 backend.build.target 传入 DOCKER_IMAGE_ARCH（x86 | arm64）选择变体。
# - x86 最终阶段放在最后：不带 --target 的裸 `docker build` 默认产出 x86。

# ============================================================
# arm64 变体（Apple Silicon / ARM 服务器）
# ============================================================
FROM maven:3.9-eclipse-temurin-21-alpine AS builder-arm64

WORKDIR /app

# 复制 Maven 配置文件
COPY pom.xml .
COPY .mvn .mvn
COPY mvnw .

# 下载依赖（利用 Docker 缓存层）
RUN ./mvnw dependency:go-offline -B

# 复制源代码
COPY src ./src

# 构建应用（跳过测试以加快构建速度，生产环境建议启用测试）
RUN ./mvnw clean package -DskipTests -B

# 运行阶段（arm64）
FROM eclipse-temurin:21-jre-alpine AS arm64

WORKDIR /app

# 添加非 root 用户
RUN addgroup -S spring && adduser -S spring -G spring

# 从构建阶段复制 JAR 文件
COPY --from=builder-arm64 /app/target/*.jar app.jar

# 更改文件所有者
RUN chown -R spring:spring /app

# 创建日志目录
RUN mkdir -p /app/logs /app/data/knowledge && chown -R spring:spring /app/logs /app/data/knowledge

# 切换到非 root 用户
USER spring:spring

# 暴露端口
EXPOSE 8080

# 健康检查
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
  CMD wget --quiet --tries=1 --spider http://localhost:8080/actuator/health || exit 1

# 启动应用
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]

# ============================================================
# x86_64 变体（默认，保持原有基础镜像）
# 注意：必须放在最后，使不带 --target 的裸 `docker build` 默认产出 x86。
# ============================================================
FROM maven:3.9-amazoncorretto-21-alpine AS builder-x86

WORKDIR /app

# 复制 Maven 配置文件
COPY pom.xml .
COPY .mvn .mvn
COPY mvnw .

# 下载依赖（利用 Docker 缓存层）
RUN ./mvnw dependency:go-offline -B

# 复制源代码
COPY src ./src

# 构建应用（跳过测试以加快构建速度，生产环境建议启用测试）
RUN ./mvnw clean package -DskipTests -B

# 运行阶段（x86_64，默认）
FROM alpine/java:21-jre AS x86

WORKDIR /app

# 添加非 root 用户
RUN addgroup -S spring && adduser -S spring -G spring

# 从构建阶段复制 JAR 文件
COPY --from=builder-x86 /app/target/*.jar app.jar

# 更改文件所有者
RUN chown -R spring:spring /app

# 创建日志目录
RUN mkdir -p /app/logs /app/data/knowledge && chown -R spring:spring /app/logs /app/data/knowledge

# 切换到非 root 用户
USER spring:spring

# 暴露端口
EXPOSE 8080

# 健康检查
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
  CMD wget --quiet --tries=1 --spider http://localhost:8080/actuator/health || exit 1

# 启动应用
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
