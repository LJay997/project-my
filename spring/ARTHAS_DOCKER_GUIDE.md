# Arthas 内嵌与 Docker 化使用指南

本文档记录 `spring` 模块基于官方 `arthas-spring-boot-starter` 内嵌 Arthas、以及通过 Docker / Docker Compose 运行与诊断的完整实现。

## 1. 目标与思路

目标：

- 不额外安装 Arthas，不手工执行 `as.sh` 或 `arthas-boot.jar` 进行 attach
- Maven 打包时把 Arthas 完整发行包内置进 fat jar
- 应用启动后自动 attach 自身进程，随时可通过 telnet / Web Console 诊断
- 通过 Docker Compose 一键启动应用、Redis 和 Arthas 诊断端口

核心机制：

- `arthas-spring-boot-starter` 通过 Spring 自动装配创建 `ArthasAgent` Bean
- 启动阶段使用 ByteBuddy 对当前 JVM 自 attach
- `arthas-packaging` 提供完整 Arthas 发行包，随 fat jar 一起分发
- 默认禁用 `stop` 命令，避免误停应用

## 2. 总体架构

```text
Spring Boot 源码
   │  mvn package（starter 传递 arthas-agent-attach + arthas-packaging）
   ▼
Fat Jar（BOOT-INF/lib 内置 3 个 arthas jar）
   │  java -jar 启动
   ▼
arthas-spring-boot-starter 自动装配
   │  创建 ArthasAgent Bean → ByteBuddy 自 attach 当前 JVM
   ▼
Arthas Server（telnet 3658 / http 8563）
   │
   ├── 宿主机 telnet / Web Console
   └── 容器内 docker exec 连接

Docker 层：Dockerfile → 镜像 spring-demo:1.0.0
           docker-compose → spring-app + redis + 健康检查 + 端口映射
```

## 3. 实现步骤

### 3.1 引入依赖

修改 `spring/pom.xml`：

```xml
<properties>
    <!-- Arthas Spring Boot Starter（4.3.x 对应 Spring Boot 2.7.x） -->
    <arthas.version>4.3.6</arthas.version>
</properties>

<dependencies>
    <!--
        Arthas 诊断工具：starter 会传递 arthas-agent-attach 与 arthas-packaging，
        经 spring-boot-maven-plugin repackage 后一并打入 fat jar，
        应用启动时自动 attach 自身进程，无需额外安装 Arthas。
    -->
    <dependency>
        <groupId>com.taobao.arthas</groupId>
        <artifactId>arthas-spring-boot-starter</artifactId>
        <version>${arthas.version}</version>
    </dependency>
</dependencies>
```

传递依赖说明：

| 依赖 | 作用 |
|---|---|
| `arthas-spring-boot-starter` | Spring Boot 自动装配 |
| `arthas-agent-attach` | 基于 ByteBuddy 的 JVM attach 能力 |
| `arthas-packaging` | 完整 Arthas 发行包（约 17MB） |

### 3.2 应用配置

修改 `spring/src/main/resources/application.yml`：

```yaml
# Arthas 内嵌诊断：fat jar 启动时自动 attach 当前进程
# 连接方式：telnet 127.0.0.1 3658  或浏览器访问 http://127.0.0.1:8563
# 默认已禁用 stop 命令；关闭内嵌可设置 spring.arthas.enabled=false
arthas:
  app-name: spring-demo
  telnet-port: 3658
  http-port: 8563

spring:
  # Arthas starter 开关（默认 true，这里显式声明便于排查）
  arthas:
    enabled: true
```

配置项说明：

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `spring.arthas.enabled` | `true` | 是否启用自动 attach |
| `arthas.app-name` | `spring.application.name` | 显示在 Arthas 控制台的应用名 |
| `arthas.ip` | 未设置（监听 127.0.0.1） | 容器场景必须设置为 `0.0.0.0` |
| `arthas.telnet-port` | `3658` | telnet 端口 |
| `arthas.http-port` | `8563` | Web Console / HTTP API 端口 |
| `arthas.username` / `arthas.password` | 未设置 | 未设置且监听 0.0.0.0 时会生成随机密码 |
| `arthas.disabled-commands` | `stop` | 默认禁用 stop 命令 |

### 3.3 Maven 打包

```bash
cd spring
mvn -DskipTests package
```

打包后 fat jar 内包含：

```text
BOOT-INF/lib/arthas-spring-boot-starter-4.3.6.jar
BOOT-INF/lib/arthas-agent-attach-4.3.6.jar
BOOT-INF/lib/arthas-packaging-4.3.6.jar
```

### 3.4 启动时自动 attach

启动日志出现：

```text
Arthas agent start success.
```

JVM 参数需要允许自 attach：

```text
-Djdk.attach.allowAttachSelf=true
```

### 3.5 容器镜像

`spring/Dockerfile`：

```dockerfile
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
```

`spring/.dockerignore`：

```text
# 只把可执行 fat jar 送进构建上下文，避免 target、日志等大目录拖慢构建
*
!target/spring-1.0-SNAPSHOT.jar
```

要点：

- 必须使用完整 JDK 镜像，JRE 可能缺少 `jdk.attach` 相关能力
- `EXPOSE` 声明应用与 Arthas 端口
- `.dockerignore` 只保留 fat jar，避免把 `target`、`logs` 等大目录送进构建上下文

### 3.6 Docker Compose 编排

`spring/docker-compose.yml` 关键配置：

```yaml
services:
  spring-app:
    build:
      context: .
      dockerfile: Dockerfile
    image: spring-demo:1.0.0
    ports:
      - "${APP_PORT:-8082}:8082"
      - "${ARTHAS_TELNET_PORT:-3658}:3658"
      - "${ARTHAS_HTTP_PORT:-8563}:8563"
    environment:
      TZ: Asia/Shanghai
      JAVA_OPTS: "-Xms512m -Xmx512m -Duser.timezone=Asia/Shanghai -Djdk.attach.allowAttachSelf=true"
      SPRING_REDIS_HOST: redis
      SPRING_REDIS_PORT: "6379"
      # 容器内 Arthas 需监听 0.0.0.0 才能通过宿主机映射端口访问
      SPRING_APPLICATION_JSON: '{"arthas":{"ip":"0.0.0.0"}}'
    depends_on:
      redis:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "timeout 3 bash -c '</dev/tcp/127.0.0.1/8082' || exit 1"]
      interval: 30s
      timeout: 5s
      retries: 5
      start_period: 60s
    volumes:
      - arthas-logs:/root/logs/arthas

  redis:
    image: redis:7-alpine
    command: ["redis-server", "--appendonly", "yes"]
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 10s
      timeout: 3s
      retries: 5

volumes:
  redis-data:
  arthas-logs:

networks:
  spring-net:
    driver: bridge
```

设计说明：

| 配置 | 作用 |
|---|---|
| `arthas.ip=0.0.0.0` | 容器内必须监听所有网卡，否则宿主机端口映射无效 |
| 端口环境变量 | 避免与本机 IDEA / 其他进程端口冲突 |
| `SPRING_REDIS_HOST=redis` | 通过容器网络服务名访问 Redis |
| `depends_on + healthcheck` | Redis 健康后再启动应用 |
| `arthas-logs` 卷 | 持久化 Arthas 输出日志 |
| 不映射 Redis 6379 | 避免与本机 Redis 冲突，应用走容器网络 |

## 4. 打包与运行命令

```bash
cd spring

# 1. 打包 fat jar（Arthas 已内置）
mvn -DskipTests package

# 2. 构建镜像
docker build -t spring-demo:1.0.0 .

# 3. 单独运行（Redis 指向宿主机）
docker run -d --name spring-demo \
  -p 8082:8082 -p 3658:3658 -p 8563:8563 \
  -e SPRING_REDIS_HOST=host.docker.internal \
  spring-demo:1.0.0

# 4. 使用 compose（自动构建 + 启动 Redis）
docker compose up -d --build

# 5. 指定宿主机端口（本机 8082/3658/8563 被占用时）
APP_PORT=18082 \
ARTHAS_TELNET_PORT=13658 \
ARTHAS_HTTP_PORT=18563 \
docker compose up -d

# 6. 常用运维命令
docker compose ps
docker compose logs -f spring-app
docker compose down
```

多架构镜像（可选）：

```bash
docker buildx build \
  --platform linux/amd64,linux/arm64 \
  -t spring-demo:1.0.0 --push .
```

如需固定宿主机端口，可在 `spring/.env` 中配置：

```properties
APP_PORT=18082
ARTHAS_TELNET_PORT=13658
ARTHAS_HTTP_PORT=18563
```

## 5. 访问与使用

### 5.1 Web Console

```text
http://127.0.0.1:18563
```

注意事项：

- 未配置密码且监听 `0.0.0.0` 时，Arthas 会生成随机密码：

```bash
cd spring
docker compose logs spring-app | grep "Generated arthas password"
```

- 用户名固定为 `arthas`，密码为日志中输出的值
- 页面右上角的 IP / Port 是 **WebSocket 连接目标**，Port 必须填宿主机映射端口（如 `18563`），不能填容器内端口 `8563`
- 未登录时服务返回 `401` 且响应体为空，浏览器可能表现为白屏

### 5.2 Telnet

```bash
telnet 127.0.0.1 13658
```

- `13658` 是 telnet 协议端口，不能用浏览器打开
- macOS 使用 `nc` 会出现 `????` 乱码，因为 `nc` 不处理 telnet 协商；可 `brew install telnet` 或使用下方容器内方式

### 5.3 容器内使用（推荐）

Starter 已把 Arthas 解压到容器 `/tmp/arthas-*` 目录，无需重新 attach：

```bash
docker exec -it spring-demo bash

cd /tmp/arthas-*
java -jar arthas-boot.jar 1
```

输出示例：

```text
[INFO] The target process already listen port 3658, skip attach.
[INFO] arthas-client connect 127.0.0.1 3658
[arthas@1]$ version
4.3.6
```

说明：

- 参数 `1` 是目标 Java 进程的 PID；容器中 Spring Boot 应用是 1 号主进程
- 不传参数会列出所有 Java 进程供选择
- 常用命令：

```bash
dashboard          # 总览
thread             # 线程
thread -n 3        # 最忙的 3 个线程
sc -d 类名          # 查看类信息
watch 类名 方法名 '{params, returnObj}'
```

## 6. 端口与配置关系

| 层级 | 配置项 | 当前值 | 说明 |
|---|---|---|---|
| 容器内部 | `arthas.ip` | `0.0.0.0` | compose 通过 `SPRING_APPLICATION_JSON` 注入 |
| 容器内部 | `arthas.telnet-port` | `3658` | 容器内端口 |
| 容器内部 | `arthas.http-port` | `8563` | 容器内端口 |
| 宿主机映射 | `ports` | `18082:8082`、`13658:3658`、`18563:8563` | 冒号左边是宿主机端口 |

修改端口有两种方式：

1. 只改宿主机端口：启动时传 `APP_PORT` / `ARTHAS_TELNET_PORT` / `ARTHAS_HTTP_PORT`
2. 改容器内端口：同时修改 `SPRING_APPLICATION_JSON` 中的 `telnet-port` / `http-port` 与 compose 映射的容器侧端口

## 7. 常见问题

### 7.1 镜像构建失败：`lookup docker.jiaxin.site: no such host`

原因：Docker Desktop 配置的镜像加速地址不可用。

处理：修改 `~/.docker/daemon.json`：

```json
"registry-mirrors": [
  "https://docker.1panel.live",
  "https://docker.m.daocloud.io"
]
```

然后重启 Docker Desktop。原配置已备份为 `~/.docker/daemon.json.bak.*`。

### 7.2 端口被占用：`bind: address already in use`

原因：本机 IDEA 中运行的应用或其他进程占用了 8082/3658/8563。

处理：使用环境变量覆盖宿主机端口，或停止占用进程：

```bash
lsof -nP -iTCP:8082 -sTCP:LISTEN
```

### 7.3 `docker-compose -f ...` 报 `unknown shorthand flag: 'f'`

原因：`docker-compose` 独立旧命令不受支持，应使用 Compose 插件形式：

```bash
docker compose -f docker-compose.yml up -d
```

### 7.4 Web Console 登录后终端区域空白

原因：页面默认连接 `127.0.0.1:8563`，而宿主机只映射了 `18563`。

处理：在页面右上角把 Port 改为 `18563`，IP 保持 `127.0.0.1`，重新连接。

### 7.5 容器内 `./as.sh` 提示 `Permission denied`

原因：解压出的脚本没有执行权限。

处理：直接使用 jar 方式：

```bash
java -jar arthas-boot.jar 1
```

## 8. 验证记录

- `mvn -DskipTests package` 构建成功，fat jar 约 155MB
- fat jar 内确认包含：
  - `arthas-spring-boot-starter-4.3.6.jar`
  - `arthas-agent-attach-4.3.6.jar`
  - `arthas-packaging-4.3.6.jar`
- `java -jar` 启动日志出现 `Arthas agent start success.`
- Docker 镜像 `spring-demo:1.0.0` 构建成功，约 1.06GB
- `docker compose up -d` 启动成功：
  - `spring-demo`：healthy
  - `spring-redis`：healthy
- 应用端口、Arthas telnet 端口、Arthas http 端口均验证可访问
- 容器内 `java -jar arthas-boot.jar 1` 可正常进入 Arthas 控制台

## 9. 实战场景演练（API 触发）

场景代码位于 `com.qq.ijay997.arthas` 包：

- `ArthasScenarioController`：暴露触发接口
- `ArthasScenarioService`：具体场景实现，后台任务使用守护线程，并限制时长与并发

应用启动后即可通过 API 触发。以下示例默认应用端口为 `8082`；使用 Docker 映射端口时替换为实际端口（如 `18082`）。

| 场景 | 请求方式 | 默认参数 |
|---|---|---|
| CPU 飙高 | `GET /api/arthas/cpu?seconds=30&threads=2` | 30 秒、2 线程 |
| 接口超时 | `GET /api/arthas/timeout?delayMs=5000` | 5000 毫秒 |
| 频繁 GC | `GET /api/arthas/gc?seconds=30&batchMb=2` | 30 秒、每次 2MB |
| 线程死锁 | `POST /api/arthas/deadlock` | 无 |
| 死锁状态 | `GET /api/arthas/deadlock/status` | 无 |
| 解除死锁 | `POST /api/arthas/deadlock/resolve` | 无 |
| 场景状态 | `GET /api/arthas/status` | 无 |

### 9.1 CPU 飙高

触发：

```bash
curl "http://localhost:8082/api/arthas/cpu?seconds=60&threads=2"
```

Arthas 观察：

```bash
dashboard
thread -n 3
profiler start
profiler status
profiler stop --format html
```

- `thread -n 3` 查看最忙的 3 个线程，线程名以 `arthas-scenario-` 开头
- `profiler stop` 生成的火焰图位于 `arthas-output`，浏览器访问 `http://127.0.0.1:8563/arthas-output/`（容器环境替换为宿主机映射端口，如 `18563`）
- 也可用 `profiler start -e wall` 观察墙钟耗时分布

### 9.2 接口超时

触发（同步阻塞，curl 会等待）：

```bash
time curl "http://localhost:8082/api/arthas/timeout?delayMs=5000"
```

Arthas 定位：

```bash
trace com.qq.ijay997.arthas.ArthasScenarioService slowBusinessMethod '#cost > 1000'
stack com.qq.ijay997.arthas.ArthasScenarioService slowBusinessMethod
profiler start -e wall
profiler stop --format html
```

`slowBusinessMethod` 是独立方法，便于 `trace` 直接命中，不会被 Controller 的其他逻辑干扰。

### 9.3 频繁 GC

触发：

```bash
curl "http://localhost:8082/api/arthas/gc?seconds=60&batchMb=2"
```

Arthas 观察：

```bash
dashboard
jvm
jfr start -n gc-demo --duration 60s -f /tmp/gc-demo.jfr
jfr status
jfr stop -r <记录ID>
```

容器内还可直接使用 JDK 自带工具：

```bash
docker exec -it spring-demo jstat -gcutil 1 1000
```

说明：

- 应用默认 `-Xmx512m`，建议 `batchMb` 不超过 4，避免把堆打满
- 任务达到时长后自动停止，可通过 `GET /api/arthas/status` 查看 `activeGcTasks`

### 9.4 线程死锁

触发：

```bash
curl -X POST "http://localhost:8082/api/arthas/deadlock"
```

接口会返回死锁线程的 ID、状态、锁持有者和栈顶信息。也可以单独查询：

```bash
curl "http://localhost:8082/api/arthas/deadlock/status"
```

Arthas 观察：

```bash
thread -b
thread
thread <线程ID>
```

- 两个线程名分别为 `arthas-deadlock-A`、`arthas-deadlock-B`
- `thread -b` 会提示存在死锁，并显示相互等待的锁

解除：

```bash
curl -X POST "http://localhost:8082/api/arthas/deadlock/resolve"
```

实现使用 `ReentrantLock.lockInterruptibly()`，可以通过中断解除；`synchronized` 造成的死锁无法用这种方式恢复。

### 9.5 场景状态

```bash
curl "http://localhost:8082/api/arthas/status"
```

返回当前 CPU 任务线程数、GC 任务数、死锁检测结果，便于确认场景是否仍在运行。

## 10. 待改进

### 安全

1. 监听 `0.0.0.0` 风险较高，建议仅在测试环境开启；生产通过 `spring.arthas.enabled=false` 或 profile 关闭
2. 随机密码不利于使用，建议固定 `arthas.username/password`，或接入 tunnel server
3. Web Console 使用 Basic Auth + 明文 HTTP，如需跨主机访问建议加 TLS 或反向代理

### 易用性

4. Web Console 默认端口 `8563` 与宿主机映射 `18563` 不一致，可考虑统一映射或在文档中固化说明
5. 端口冲突依赖启动参数，建议提交 `.env.example`
6. `application.properties` 的 `server.port=8082` 会覆盖 yml 的 `8080`，配置分散易误解，建议合并

### 工程化

7. 镜像约 1.06GB，可通过多阶段构建、layertools 分层或 Jib 优化；当前依赖宿主机先执行 `mvn package`
8. 健康检查仅为 TCP 端口探测，可引入 `spring-boot-starter-actuator` 改为 `/actuator/health`，同时启用 `/actuator/arthas`
9. 仓库中旧的自定义 `arthas-spring-boot-starter` 模块与官方 Starter 同名，建议删除或标注为实验代码
10. 镜像源 `docker.1panel.live` / `docker.m.daocloud.io` 需持续关注可用性
11. 目前仅验证本机 arm64 镜像，`linux/amd64` 多架构构建与 CI 尚未验证