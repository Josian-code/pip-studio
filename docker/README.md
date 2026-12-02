# Pip Studio 部署指南

[English](./README.en.md)

本文面向首次部署、更新和本地开发。完整部署只使用仓库根目录的 `docker/docker-compose.yml`。`docker/` 下的其他 Compose 文件用于单独启动某个依赖或调试服务。

## 部署拓扑

```text
浏览器
  -> pip-studio（Spring Boot：前端 static + API）
      -> PostgreSQL / Redis / MinIO
      -> RSSHub / RSS-Bridge
      -> Feedparser / Readability / Trafilatura / Browser Worker
      -> 模型服务与微信公众号接口
```

`pip-studio` 是模块化单体应用。前端构建产物会在 Docker 多阶段构建时复制到 `src/main/resources/static`，Spring Boot 在 `/pip/` 下提供页面和 API。PostgreSQL 保存业务事实，Redis 保存会话、缓存、锁和队列状态，MinIO 保存图片、附件、发布包附件和执行产物。

## 运行要求

- Docker Engine 或 Docker Desktop
- Docker Compose v2
- Git
- 能访问容器镜像、npm registry 和 Maven Central 的网络

宿主机不需要安装 JDK、Maven、Node.js、PostgreSQL、Redis 或 MinIO。它们都在 Compose 或镜像构建阶段提供。

首次构建会下载前端与后端依赖和 Browser Worker 所需的 Chromium 镜像，请为构建缓存与媒体对象预留磁盘。运行资源取决于同时采集任务、浏览器渲染并发和素材数量，生产环境应按实际负载评估。

## 首次配置

### 1. 获取源码

```bash
git clone https://github.com/Josian-code/pip-studio-java.git
cd pip-studio-java
```

### 2. 检查 Compose 模板

完整部署配置集中在 [`docker-compose.yml`](./docker-compose.yml)，不依赖 `.env` 文件。先检查模板中的占位符：

```bash
rg -n "change[_-]me|MINIO_PUBLIC_ENDPOINT|HOTSPOT_FETCH_PROXY|RSSBRIDGE_PROXY" docker/docker-compose.yml
```

至少修改检查命令列出的所有 `change_me` 和 `change-me` 示例凭据，并同步修改同一凭据在初始化容器、Worker 和应用容器中的配置：

| 凭据 | 需要保持一致的服务 |
| --- | --- |
| PostgreSQL 密码 | `postgres`、`database-init`、`pip-studio` |
| Redis 密码 | `redis`、`rsshub`、`pip-studio` |
| MinIO 密码 | `minio`、`minio-init`、`pip-studio` |
| Worker Token | 对应 Worker 和 `pip-studio` |

再按部署环境确认以下值：

- `MINIO_PUBLIC_ENDPOINT` 必须是浏览器能访问的 MinIO API 或网关地址。它不是 Docker 内网地址。
- `HOTSPOT_FETCH_PROXY_HOST` 和 `HOTSPOT_FETCH_PROXY_PORT` 是应用抓取外部来源时使用的代理。直连时将主机清空、端口设为 `0`，并关闭 `HOTSPOT_FETCH_ALLOW_FAKE_IP_NETWORK`。
- `RSSHUB`、`RSS-Bridge` 和 `Browser Worker` 的代理变量必须使用容器能够访问的地址。模板中的 `host.docker.internal:7890` 只适用于宿主机有该代理监听端口的环境。
- 没有公网 HTTPS 回调地址时保持 `HOTSPOT_WEBSUB_ENABLED=false`。
- 多实例部署时，为每个应用实例设置唯一的 `PIP_STUDIO_ID_WORKER_ID`，并注入稳定的 `PIP_STUDIO_PUBLISH_INSTANCE_ID` 和 `PIP_STUDIO_PUBLISH_ADAPTER_DEPLOY_VERSION`。

生产环境使用外置密钥管理系统或受控的部署机密注入凭据。不要把真实模型密钥、平台密钥、Cookie、MinIO 密钥或 Worker Token 提交到仓库。

### 管理员首次部署清单

部署到可被其他用户访问的服务器前，请按以下顺序检查：

1. 替换全部数据库、中间件和 Worker 演示凭据，确认所有消费者同步更新。
2. 检查宿主机端口映射。产品服务 19091 和 MinIO API 19000 默认监听所有网卡，PostgreSQL、Redis 和 Worker 调试端口只绑定本机回环地址。
3. 在应用前配置 HTTPS 网关、域名、访问日志、请求超时和文件上传限制。对象存储地址必须能从浏览器通过 HTTPS 访问。
4. 检查 MinIO 初始化服务的 Bucket 策略。当前匿名下载设置供本机演示使用，不等于私有素材权限方案。
5. 为账号平台凭据配置长期稳定的 AES-256-GCM 加密密钥，保存 key ID，并将密钥放入秘密管理系统或权限受控的配置文件。
6. 分别备份 PostgreSQL、MinIO 对象和凭据加密密钥。先验证恢复路径，再导入真实账号和素材。
7. 以普通用户测试注册、手工编辑、文件上传和预览。接入模型或公众号时，使用专用测试账号核验权限、计费和外部动作。

此 Compose 是单机功能验证模板，不自动提供域名、TLS、公开部署访问控制、异地备份、灾难恢复或高可用。

### 3. 校验配置

```bash
docker compose -f docker/docker-compose.yml config --quiet
docker compose -f docker/docker-compose.yml --profile app config --quiet
```

## 完整 Docker 部署

### 构建和启动

```bash
docker compose -f docker/docker-compose.yml --profile app build
docker compose -f docker/docker-compose.yml --profile app up -d
docker compose -f docker/docker-compose.yml --profile app ps -a
```

构建阶段会依次完成以下工作：

1. 使用 Node.js 构建 `frontend/` 创作者前台。
2. 使用 Maven 和 Java 21 编译 Spring Boot，并将前台静态资源放入 JAR。
3. 构建四个解析 Worker 镜像。
4. 拉取 RSSHub 和 RSS-Bridge 镜像。

首次启动会先等待 PostgreSQL、Redis 和 MinIO 健康，再执行数据库和 Bucket 初始化。数据库初始化容器按模块顺序执行 `sql/*/01_schema.sql` 和初始化数据。它使用 `database_init_state` Volume 保存完成标记，后续重启不会重复初始化。

查看初始化结果：

```bash
docker compose -f docker/docker-compose.yml logs -f database-init minio-init
```

### 访问地址

| 服务 | 地址 | 用途 |
| --- | --- | --- |
| 创作者前台和 API | `http://localhost:19091/pip/` | 产品入口 |
| Actuator 健康检查 | `http://localhost:19091/pip/actuator/health` | 存活与就绪检查 |
| PostgreSQL | `127.0.0.1:15432` | 本机调试 |
| Redis | `127.0.0.1:16379` | 本机调试 |
| MinIO API | `http://localhost:19000` | 对象访问 |
| MinIO Console | `http://localhost:19001` | 对象管理 |
| RSSHub | `http://127.0.0.1:1200` | 本机调试 |
| RSS-Bridge | `http://127.0.0.1:3000` | 本机调试 |
| Feedparser Worker | `http://127.0.0.1:19092` | 本机调试 |
| Readability Worker | `http://127.0.0.1:19093` | 本机调试 |
| Trafilatura Worker | `http://127.0.0.1:19094` | 本机调试 |
| Browser Worker | `http://127.0.0.1:19095` | 本机调试 |

PostgreSQL、Redis、Worker、RSSHub 和 RSS-Bridge 的端口默认仅绑定本机。MinIO API 当前绑定所有宿主机网卡，以支持浏览器直连预览。生产部署应通过网关限制访问，并为对象访问配置 HTTPS 和最小权限策略。

### 管理后台打包

完整应用镜像默认只包含创作者前台。管理后台位于 `web-admin/apps/web-antd`，使用 pnpm 工作区单独构建。注意默认的 docker/app/Dockerfile 会在镜像构建期间清空 static 目录，再把创作者前台复制进去。单独执行静态资源同步不会让管理后台进入默认 Compose 镜像：

```bash
cd web-admin
corepack enable
pnpm install --frozen-lockfile
pnpm run build:antd
cd ..
```

构建结果位于 `web-admin/apps/web-antd/dist`。可以通过 Nginx 或同源网关单独托管该目录并转发 /pip/ API。也可以在宿主机完成双前端构建、资源同步和 Spring Boot JAR 打包：

```bash
cd frontend
npm ci
npm run build:backend
cd ..
mvn -DskipTests package
```

build:backend 会生成两个前端、同步到 src/main/resources/static 并核对静态产物。由 Maven 直接生成的 JAR 可以包含两个前端。默认 Compose Dockerfile 仍只构建创作者前台。

## 本地开发

### IDEA 运行后端

先只启动依赖服务，不启动 `pip-studio` 应用容器：

```bash
docker compose -f docker/docker-compose.yml up -d
```

本地开发需要 JDK 21、Maven 和 Node.js 22。管理后台使用 pnpm 10.33.4，运行环境要求 Node.js 22.18 或 24。完整 Docker 部署不需要在宿主机安装这些工具。

在 IDEA 中以 `dev` profile 启动 `PipStudioApplication`。后端监听 `http://localhost:9999/pip/`，Vite 默认把前端 API 代理到该地址。

前端开发：

```bash
cd frontend
cp .env.example .env.local
npm ci
npm run dev
```

`.env.local` 中的 `VITE_BASE_PATH`、`VITE_PUBLIC_PATH` 应保持 `/pip/`。如果后端端口或对象存储端口不同，再修改对应的 `VITE_DEV_BACKEND_TARGET` 和 `VITE_DEV_OBJECT_STORAGE_TARGET`。

### 账号凭据加密密钥

账号连接凭据使用 AES-256-GCM 加密保存。开发环境从 `.local/credential-encryption.properties` 或环境变量读取密钥。该文件已被 Git 忽略：

```bash
mkdir -p .local
```

创建 `.local/credential-encryption.properties`，内容如下：

```properties
pip-studio.credential-encryption.active-key-id=v1
pip-studio.credential-encryption.keys.v1=<base64-encoded-32-byte-key>
```

生成一个密钥：

```bash
openssl rand -base64 32
```

同一数据库中的历史凭据必须使用原密钥解密。不要删除正在使用的密钥，也不要为了重新部署而随机生成替代密钥。生产环境必须为所有实例注入相同的密钥环。

### 模型配置

模型配置在工作空间内维护。数据库种子只提供 `api.example.invalid` 和占位模型，不会把真实 API Key 写入仓库。首次使用 AI 创作前，在工作空间的模型配置中填写可用的 Provider、Base URL、模型名称和密钥。

## 运维

### 备份与恢复

恢复时必须同时考虑 PostgreSQL 业务记录、MinIO 对象和账号凭据加密密钥。仅有 SQL 转储无法恢复图片，丢失加密密钥则无法读回已经保存的平台凭据。将备份放到与应用服务器隔离且权限受控的位置。

暂停会修改数据的应用后，生成 PostgreSQL 自定义格式转储：

```bash
mkdir -p backups
docker exec pip-studio-postgres pg_dump -U pip_studio -d pip_studio -Fc > backups/pip_studio.dump
```

使用 MinIO Client 将 Bucket 镜像到已加密并受控的备份目录：

```bash
mc alias set local http://localhost:19000 pip_studio_minio '<MINIO_PASSWORD>'
mc mirror --preserve local/pip-studio ./backups/pip-studio-objects
```

MinIO Client 会将访问密钥保存在本机客户端配置中。请使用受限的部署账号和备份目录，不要在共享终端展示生产密钥。

恢复到空数据库与正确的空 Bucket 后，先恢复对象，再恢复 SQL 数据：

```bash
mc mirror --preserve ./backups/pip-studio-objects local/pip-studio
cat backups/pip_studio.dump | docker exec -i pip-studio-postgres pg_restore -U pip_studio -d pip_studio --no-owner --clean --if-exists
```

以上命令使用当前单机 Compose 的容器名称和默认数据库名。生产恢复前请在隔离环境验证 PostgreSQL 版本、扩展、Bucket 策略、对象访问地址以及账号凭据解密密钥。正式恢复前停止应用和 Worker，避免恢复期间继续产生写入。

查看日志：

```bash
docker compose -f docker/docker-compose.yml --profile app logs -f pip-studio
docker compose -f docker/docker-compose.yml logs -f database-init minio-init
docker compose -f docker/docker-compose.yml logs -f rsshub rss-bridge feedparser-worker readability-worker trafilatura-worker browser-worker
```

更新代码并重新构建：

```bash
git pull
docker compose -f docker/docker-compose.yml --profile app build
docker compose -f docker/docker-compose.yml --profile app up -d
```

不要为了更新镜像删除 PostgreSQL、Redis、MinIO 或初始化状态 Volume。涉及表结构的升级应先阅读对应版本说明，并在备份后执行迁移。

停止服务但保留数据：

```bash
docker compose -f docker/docker-compose.yml --profile app down
```

彻底删除当前 Compose 的容器和数据，仅用于开发环境重建。此命令不能作为常规升级步骤：

```bash
docker compose -f docker/docker-compose.yml --profile app down -v
```

## 验证

后端测试：

```bash
mvn test
```

前端最小检查：

```bash
cd frontend
npm run build
```

完整前端和静态资源检查：

```bash
cd frontend
npm run lint -- --max-warnings 0
npm run stylelint -- --max-warnings 0
npm run test
npm run build:backend
```

## 故障排查

### `pip-studio` 一直没有启动

先看依赖和初始化日志：

```bash
docker compose -f docker/docker-compose.yml --profile app ps -a
docker compose -f docker/docker-compose.yml logs --tail=200 database-init minio-init pip-studio
```

常见原因是密码没有在服务之间同步、MinIO 公网地址仍是占位值，或 Browser Worker 的镜像无法拉取。

### 能打开页面但图片预览失败

检查 `MINIO_PUBLIC_ENDPOINT` 是否能从浏览器访问，并确认 MinIO API 端口没有被防火墙拦截。应用访问 MinIO 使用 `MINIO_ENDPOINT`，浏览器预览使用 `MINIO_PUBLIC_ENDPOINT`，两者可以不同。

### 热点或订阅抓取失败

先确认 RSSHub、RSS-Bridge 和对应 Worker 健康，再检查代理主机、端口和 `NO_PROXY`。没有代理的环境应同时关闭 fake-IP 解析选项，不能只清空代理地址。

### 本地登录后凭据无法解密

确认 `.local/credential-encryption.properties` 的 `active-key-id` 和对应密钥仍然存在，并且 Base64 解码后正好是 32 字节。修改密钥后，旧账号连接凭据不会自动恢复。

## 安全边界

- 所有生产密码、模型密钥、平台授权和 Worker Token 都从部署机密注入。
- 生产环境只向公网开放网关后的 Pip Studio 和必要的对象存储访问地址。
- Browser Worker、代理和 WebSub 会访问外部网络，应在内网隔离、鉴权、限流和审计条件下启用。
- 公众号适配器当前创建草稿，不绕过平台审核或代替运营者公开发布。
- 根目录已有 Apache License 2.0 文本，但版权声明仍是模板占位符。公开部署前请确认许可证适用范围并填写正确的版权声明。
