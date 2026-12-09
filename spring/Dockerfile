# 使用完整 JDK 镜像：Arthas 自 attach 依赖 jdk.attach 模块与 java 可执行文件
FROM eclipse-temurin:21-jdk

WORKDIR /app

ENV TZ=Asia/Shanghai \
    JAVA_OPTS="-Xms512m -Xmx512m -Duser.timezone=Asia/Shanghai -Djdk.attach.allowAttachSelf=true"

# 前置步骤：在 spring 目录执行 mvn -DskipTests package
COPY target/spring-1.0-SNAPSHOT.jar /app/app.jar

# 8082 应用端口（application.properties 中 server.port）
# 3658 Arthas telnet 端口；8563 Arthas http 端口
EXPOSE 8082 3658 8563

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]