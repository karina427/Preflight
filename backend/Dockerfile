# 过关 Preflight 后端镜像
# 多阶段构建：Maven 编译 → 精简 JRE 运行

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app

# 非 root 用户运行
RUN useradd -r -m -u 1001 preflight || true
USER 1001

COPY --from=build /build/target/preflight-server-1.0.0.jar app.jar

ENV SPRING_PROFILES_ACTIVE=prod \
    WORKSPACE_ROOT=/app/data/workspace \
    SERVER_ADDRESS=0.0.0.0 \
    DOCKER_ENABLED=false \
    AI_ENABLED=false

# 容器内监听 8083；平台会通过 PORT 环境变量覆盖
EXPOSE 8083

ENTRYPOINT ["java", "-Xms128m", "-Xmx512m", "-Dfile.encoding=UTF-8", "-Duser.timezone=Asia/Shanghai", "-jar", "/app/app.jar"]
