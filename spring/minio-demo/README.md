# minio-demo

基于 Spring Boot 3.x 的 MinIO 预签名直传 + SXSSF 大数据量 Excel 导出演示项目。

核心设计理念：**后端任何服务都不接触文件字节流**，只负责签发预签名 URL 和记录元数据；文件的上传、下载全部由客户端（前端）直接与 MinIO 交互。

---

## 目录

- [1. 项目概述](#1-项目概述)
- [2. 功能特性](#2-功能特性)
- [3. 技术栈](#3-技术栈)
- [4. 环境依赖](#4-环境依赖)
- [5. 目录结构](#5-目录结构)
- [6. 安装部署步骤](#6-安装部署步骤)
- [7. 配置说明](#7-配置说明)
- [8. 功能操作指南](#8-功能操作指南)
- [9. cURL 命令示例](#9-curl-命令示例)
- [10. 常见错误场景与排查方案](#10-常见错误场景与排查方案)
- [11. 验证标准](#11-验证标准)

---

## 1. 项目概述

`minio-demo` 是一个独立的 Spring Boot 演示应用，演示两种典型的大文件处理方案：

1. **对象存储直传**：后端通过 MinIO 官方 SDK 签发「预签名 URL」（Presigned URL），客户端直接向 MinIO 上传/下载文件，文件流不经过后端服务器，减轻后端带宽与内存压力。
2. **大数据量导出**：使用 Apache POI 的 `SXSSFWorkbook` 流式写入机制，将 10 万行测试数据导出为 Excel，内存占用控制在较低水平，避免 `OutOfMemoryError`。

### 核心接口一览

| 方法 | 路径 | 作用 |
|------|------|------|
| POST | `/api/minio/presign` | 签发上传(PUT)与下载(GET)预签名 URL |
| POST | `/api/minio/metadata` | 记录文件元数据 |
| GET | `/api/minio/metadata/{objectName}` | 查询文件元数据 |
| GET | `/api/export/excel?rows=100000` | 流式导出 Excel 文件 |

---

## 2. 功能特性

- **预签名直传**：后端仅返回 `uploadUrl`（PUT）与 `downloadUrl`（GET），不接触文件流。
- **对象名自动生成**：按「日期目录 + UUID + 扩展名」组织对象键，避免重名、便于归档。
- **存储桶懒初始化**：应用启动或首次调用时自动检查并创建 `demo-bucket`。
- **元数据管理**：内存版元数据记录与查询（演示用，可替换为数据库）。
- **SXSSF 流式导出**：窗口 100 行，其余数据刷盘临时文件，10 万行内存占用极低。
- **RFC 5987 文件名**：`Content-Disposition` 支持中文文件名，浏览器可直接下载。
- **全局异常处理**：统一捕获 MinIO 异常、文件读写异常、参数校验异常，返回规范化响应。
- **配置外置**：所有连接参数、桶名、有效期均通过 `application.yml` 管理，无硬编码。

---

## 3. 技术栈

| 组件 | 版本 | 说明 |
|------|------|------|
| Spring Boot | 3.2.5 | `spring-boot-starter-web` |
| JDK | 17+ | 编译目标 17（本机 Java 21 也可运行） |
| MinIO SDK | 8.5.10 | `io.minio:minio` 官方 SDK |
| Apache POI | 5.2.5 | `poi-ooxml`（含 SXSSF） |
| Lombok | 随 Boot | 简化样板代码 |
| Spring Validation | 随 Boot | `@Valid` 参数校验 |

---

## 4. 环境依赖

- **JDK**：17 及以上（`java -version` 确认）。
- **Maven**：3.6+（`mvn -version` 确认）。
- **Docker / Docker Compose**：用于运行 MinIO 容器。
- **MinIO**：本示例基于本地已存在的 `share_minio` 容器，端点 `http://localhost:9000`，账号 `admin / admin123456`。

> 若没有现成 MinIO，可用任意 MinIO 实例，只需修改 `application.yml` 中的 `minio.*` 配置即可。

---

## 5. 目录结构

```
minio-demo/
├── pom.xml
├── README.md
├── implementation-notes.html
└── src/main/
    ├── resources/
    │   └── application.yml
    └── java/com/qq/ijay997/miniodemo/
        ├── MinioDemoApplication.java      # 启动类
        ├── config/
        │   ├── MinioProperties.java       # 配置属性绑定
        │   └── MinioConfig.java           # MinioClient Bean
        ├── controller/
        │   ├── FileController.java        # 预签名 + 元数据接口
        │   └── ExportController.java      # Excel 导出接口
        ├── service/
        │   ├── MinioService.java          # 预签名/元数据逻辑
        │   └── ExportService.java         # SXSSF 导出逻辑
        ├── dto/
        │   ├── Result.java                # 统一响应
        │   ├── PresignRequest.java        # 预签名请求
        │   ├── PresignResponse.java       # 预签名响应
        │   └── UploadMetadataRequest.java # 元数据请求
        └── exception/
            └── GlobalExceptionHandler.java # 全局异常处理
```

---

## 6. 安装部署步骤

### 6.1 启动 MinIO

确保本地 MinIO 容器已运行：

```bash
# 启动已有的 MinIO（示例为 share_minio 容器对应的 compose 文件）
docker compose -f /Users/jay/IdeaProjects/config-my/docker/minio/docker-compose.yml up -d

# 验证健康检查
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:9000/minio/health/live
# 期望输出：200
```

### 6.2 编译项目

```bash
cd /Users/jay/Documents/ideaProject/demo/project-my/spring/minio-demo
mvn clean compile
```

### 6.3 启动应用

```bash
# 限制堆内存 512MB，用于验证 SXSSF 导出无 OOM
mvn spring-boot:run -Dspring-boot.run.jvmArguments="-Xmx512m"
```

启动成功后，观察日志出现：

```
Tomcat started on port 8090 (http)
Started MinioDemoApplication in x.xxx seconds
```

### 6.4 验证服务

```bash
curl -s http://localhost:8090/api/minio/metadata/not-exist
# 期望返回：{"code":0,"message":"success","data":null}
```

---

## 7. 配置说明

所有配置位于 [application.yml](src/main/resources/application.yml)：

| 配置项 | 默认值 | 说明 |
|--------|--------|------|
| `server.port` | `8090` | 应用端口 |
| `minio.endpoint` | `http://localhost:9000` | MinIO 端点 |
| `minio.access-key` | `admin` | 访问密钥 |
| `minio.secret-key` | `admin123456` | 秘密密钥 |
| `minio.bucket` | `demo-bucket` | 存储桶名称 |
| `minio.presign-expiry-seconds` | `600` | 预签名 URL 有效期（秒） |

---

## 8. 功能操作指南

### 8.1 文件上传完整流程

文件上传采用「预签名直传」模式，共三步：

```
┌────────┐  ① POST /presign  ┌────────┐
│  前端   │ ────────────────> │  后端   │
│        │ <──────────────── │ (Spring)│
│        │  ② 返回 uploadUrl  └────────┘
│        │        + downloadUrl + objectName
│        │
│        │  ③ 携带文件字节 PUT 直传
│        │ ──────────────────────────────> ┌────────┐
│        │ <────────────────────────────── │ MinIO  │
│        │          ④ 上传成功             └────────┘
│        │
│        │  ⑤ POST /metadata 记录元数据 → 后端
└────────┘
```

**第 1 步：调用后端签发预签名 URL**

向后端 `POST /api/minio/presign` 传入原始文件名，后端返回：

- `objectName`：后端生成的对象键（后续下载、元数据都要用）。
- `uploadUrl`：PUT 预签名 URL，用于上传。
- `downloadUrl`：GET 预签名 URL，用于下载验证。

**第 2 步：前端直接 PUT 到 MinIO**

前端（浏览器或命令行）携带文件字节，直接向 `uploadUrl` 发起 `PUT` 请求。**该请求不经过后端**。

**第 3 步（可选）：记录元数据**

上传成功后，调用 `POST /api/minio/metadata` 记录 `objectName`、原始文件名、大小等信息。

### 8.2 文件下载完整流程

文件下载同样走预签名 URL，不经过后端：

1. 从第 1 步的响应中获取 `downloadUrl`（GET 预签名 URL）。
2. 客户端直接 `GET downloadUrl` 即可下载到原文件。
3. 若 `downloadUrl` 已过期，需重新调用 `/presign` 接口签发新的 URL。

> 说明：`downloadUrl` 由 `presign` 接口一次性返回，有效期默认 600 秒（10 分钟）。过期后需重新签发。

### 8.3 大数据量 Excel 导出

直接调用导出接口即可，浏览器会触发下载：

```
GET /api/export/excel?rows=100000
```

- `rows` 参数控制导出数据行数（不含表头），默认 100000。
- 响应头包含 `Content-Disposition: attachment; filename*=UTF-8''export_100000.xlsx`。
- 使用 SXSSF 流式写入，内存占用低。

---

## 9. cURL 命令示例

> 以下命令均在应用启动（端口 `8090`）后执行。所有示例以 `http://localhost:8090` 为基地址，请按实际环境替换。

### 9.1 签发预签名 URL

**命令：**

```bash
curl -X POST "http://localhost:8090/api/minio/presign" \
  -H "Content-Type: application/json" \
  -d '{"fileName":"hello.txt","contentType":"text/plain"}'
```

**参数说明：**

| 参数 | 含义 | 填写要求 |
|------|------|----------|
| `-X POST` | 使用 POST 方法 | 固定 |
| `-H "Content-Type: application/json"` | 声明请求体为 JSON | 固定，必须携带 |
| `-d '{...}'` | 请求体（JSON） | 见下方字段说明 |

**请求体字段：**

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `fileName` | string | 是 | 原始文件名，用于推断对象扩展名，如 `hello.txt` |
| `contentType` | string | 否 | 文件 MIME 类型，如 `text/plain`，仅作元数据参考 |

**响应示例：**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "bucket": "demo-bucket",
    "objectName": "2026/11/21/0dbd4b04a03646a4a5ef28a128035c35.txt",
    "uploadUrl": "http://localhost:9000/demo-bucket/2026/11/21/xxx.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=...&X-Amz-Signature=...",
    "downloadUrl": "http://localhost:9000/demo-bucket/2026/11/21/xxx.txt?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=...&X-Amz-Signature=...",
    "expiresInSeconds": 600
  }
}
```

其中 `uploadUrl` 与 `downloadUrl` 里包含 `&`、`%` 等特殊字符，**在命令行使用时必须用双引号包裹**。

### 9.2 文件上传（PUT 直传）

拿到 `uploadUrl` 后，客户端直接将本地文件字节 PUT 到 MinIO：

```bash
# 准备一个测试文件
echo "hello minio demo" > /tmp/hello.txt

# 将 <uploadUrl> 替换为 9.1 响应中的 uploadUrl（含完整签名参数，需用引号包裹）
curl -X PUT --data-binary @/tmp/hello.txt "<uploadUrl>"
```

**参数说明：**

| 参数 | 含义 | 填写要求 |
|------|------|----------|
| `-X PUT` | 使用 PUT 方法（与预签名 URL 的签名方法一致） | 固定为 PUT |
| `--data-binary @/tmp/hello.txt` | 以二进制方式上传文件内容，`@` 后跟本地文件路径 | 替换为你的文件路径 |
| `"<uploadUrl>"` | 9.1 返回的 `uploadUrl` | 必须用引号包裹，避免 `&` 被 shell 解析 |

**成功标志：** 命令无报错，返回 200 状态码（`curl` 默认静默，可加 `-v` 查看）。

> 说明：预签名 URL 的 `X-Amz-SignedHeaders=host`，因此上传时是否携带 `Content-Type` 均不影响签名校验。如需指定 `Content-Type` 可加 `-H "Content-Type: text/plain"`，但对象默认按 `application/octet-stream` 存储。

### 9.3 文件下载

拿到 `downloadUrl` 后，客户端直接 GET 下载：

```bash
# 将 <downloadUrl> 替换为 9.1 响应中的 downloadUrl
curl -o /tmp/downloaded.txt "<downloadUrl>"

# 校验下载内容与原文件一致
diff /tmp/hello.txt /tmp/downloaded.txt && echo "内容一致"
```

**参数说明：**

| 参数 | 含义 | 填写要求 |
|------|------|----------|
| `-o /tmp/downloaded.txt` | 将响应体保存为文件 | 替换为目标路径 |
| `"<downloadUrl>"` | 9.1 返回的 `downloadUrl` | 必须用引号包裹 |

### 9.4 记录文件元数据

上传成功后，将 `objectName` 等信息回传后端记录：

```bash
curl -X POST "http://localhost:8090/api/minio/metadata" \
  -H "Content-Type: application/json" \
  -d '{
    "objectName": "2026/11/21/0dbd4b04a03646a4a5ef28a128035c35.txt",
    "originalName": "hello.txt",
    "contentType": "text/plain",
    "size": 16,
    "remark": "demo 上传"
  }'
```

**请求体字段：**

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `objectName` | string | 是 | 9.1 返回的对象键 |
| `originalName` | string | 否 | 原始文件名 |
| `contentType` | string | 否 | MIME 类型 |
| `size` | number | 否 | 文件大小（字节） |
| `remark` | string | 否 | 备注 |

### 9.5 查询文件元数据

```bash
# 将 <objectName> 替换为实际对象键（路径中的 / 需保留）
curl -s "http://localhost:8090/api/minio/metadata/2026/11/21/0dbd4b04a03646a4a5ef28a128035c35.txt"
```

### 9.6 导出 Excel

```bash
# 导出 10 万行，保存为本地文件
curl -o /tmp/export_100000.xlsx "http://localhost:8090/api/export/excel?rows=100000"

# 查看响应头（含 Content-Disposition）
curl -D - -o /dev/null "http://localhost:8090/api/export/excel?rows=100000" \
  | grep -iE "content-(type|disposition)"
```

**参数说明：**

| 参数 | 含义 | 填写要求 |
|------|------|----------|
| `rows` | 导出数据行数（不含表头） | 正整数，默认 100000 |

### 9.7 一键端到端脚本（可选）

以下脚本用 `jq` 自动提取响应中的 URL，完成「签发 → 上传 → 下载 → 校验」全流程：

```bash
#!/usr/bin/env bash
set -euo pipefail

BASE="http://localhost:8090"
echo "hello minio demo $(date)" > /tmp/hello.txt

# 1. 签发预签名 URL
RESP=$(curl -s -X POST "$BASE/api/minio/presign" \
  -H "Content-Type: application/json" \
  -d '{"fileName":"hello.txt","contentType":"text/plain"}')

UPLOAD_URL=$(echo "$RESP" | jq -r '.data.uploadUrl')
DOWNLOAD_URL=$(echo "$RESP" | jq -r '.data.downloadUrl')
OBJECT_NAME=$(echo "$RESP" | jq -r '.data.objectName')
echo "objectName=$OBJECT_NAME"

# 2. PUT 直传
curl -s -X PUT --data-binary @/tmp/hello.txt "$UPLOAD_URL"

# 3. GET 下载并校验
curl -s -o /tmp/downloaded.txt "$DOWNLOAD_URL"
diff /tmp/hello.txt /tmp/downloaded.txt && echo "✅ 上传下载校验通过"
```

> 若未安装 `jq`，可用 `python3 -c 'import json,sys; print(json.load(sys.stdin)["data"]["uploadUrl"])'` 替代。

---

## 10. 常见错误场景与排查方案

### 10.1 连接被拒绝（Connection refused）

```
curl: (7) Failed to connect to localhost port 8090: Connection refused
```

**原因与排查：**
- 应用未启动或未就绪。检查启动日志是否出现 `Started MinioDemoApplication`。
- 端口被占用或配置错误。确认 `application.yml` 中 `server.port=8090`。
- 排查命令：`lsof -i :8090`。

### 10.2 MinIO 不可用

```
MinIO 操作失败: connection refused / Connect to localhost:9000 failed
```

**原因与排查：**
- MinIO 容器未启动。执行：

```bash
docker compose -f /Users/jay/IdeaProjects/config-my/docker/minio/docker-compose.yml up -d
curl http://localhost:9000/minio/health/live   # 期望 200
```

- 确认 `minio.endpoint`、`minio.access-key`、`minio.secret-key` 与 MinIO 实际配置一致。

### 10.3 预签名 URL 上传返回 403 AccessDenied / SignatureDoesNotMatch

```
<Error><Code>SignatureDoesNotMatch</Code>...
```

**原因与排查：**
- URL 被截断或丢失签名参数：URL 含 `&`，命令行必须用**双引号**包裹，否则 shell 会把 `&` 之后的内容当后台命令，导致签名不完整。
- 预签名 URL 已过期：默认有效期 600 秒，过期后需重新调用 `/presign` 签发。
- 使用了错误的方法：`uploadUrl` 必须用 `PUT`，`downloadUrl` 必须用 `GET`。
- 本地时间与 MinIO 时间偏差过大：预签名校验依赖时间，需确保主机时钟同步。

### 10.4 下载文件为空或内容不正确

**原因与排查：**
- 未先上传就下载：预签名 URL 只是「授权签名」，不代表对象已存在。必须先完成 PUT 上传，再 GET 下载。
- `objectName` 路径写错：对象键包含 `/`（如 `2026/11/21/xxx.txt`），查询元数据时需原样保留完整路径。
- 下载的文件大小显示 0：确认 `uploadUrl` PUT 是否成功（用 `curl -v` 查看状态码）。

### 10.5 参数校验错误

```json
{"code":4001,"message":"fileName 不能为空","data":null}
```

**原因与排查：**
- `fileName`（预签名）或 `objectName`（元数据）为必填项，需在 JSON 请求体中正确传入。
- 确认请求头为 `Content-Type: application/json`，否则请求体不会被按 JSON 解析。

### 10.6 导出时内存溢出（OutOfMemoryError）

**原因与排查：**
- 本项目已使用 SXSSF 流式写入（窗口 100 行），正常 10 万行不应 OOM。
- 若仍出现，确认启动时限制了堆并观察是否由其他组件占用：

```bash
mvn spring-boot:run -Dspring-boot.run.jvmArguments="-Xmx512m"
```

- 导出完成后日志会打印 `导出完成，行数=100000, 耗时=xxxms`，可据此判断是否正常。

### 10.7 元数据查询返回 data 为 null

**原因：**
- 元数据存储在内存 `ConcurrentHashMap` 中，应用重启后即丢失；且必须先用 `/metadata` 记录后查询才有效。这是演示设计，生产环境应替换为持久化存储。

---

## 11. 验证标准

以下为项目验收标准及本示例实测结果：

| 验证项 | 标准 | 实测结果 |
|--------|------|----------|
| 上传 → 下载一致性 | 预签名 URL 可下载到原文件 | ✅ 通过 |
| 导出耗时 | 10 万行 < 10 秒 | ✅ 约 2.3 秒 |
| 导出行数 | 10 万数据 + 1 表头 = 100001 行 | ✅ 通过 |
| 内存占用 | 堆 < 512MB，无 OOM | ✅ 通过（`-Xmx512m` 下运行） |
| Content-Disposition | 支持浏览器直接下载 | ✅ 通过（RFC 5987 中文文件名） |

---

> 更多设计决策、偏差、权衡与未决问题，见 [implementation-notes.html](implementation-notes.html)。
