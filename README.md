<p align="center">
  <img src="./frontend/public/brand-assets/pip-brand-icon.png" alt="Pip Studio" width="96" height="96" />
</p>

<h1 align="center">Pip Studio</h1>

<p align="center">
  <strong>个人 IP 和账号矩阵的智能自媒体运营工作室</strong>
</p>

<p align="center">
  把灵感发现、内容创作、素材管理、平台适配、发布准备和数据复盘组织成一套持续运转的自媒体运营系统。
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 3.5.16" />
  <img src="https://img.shields.io/badge/Vue-3-42B883?style=flat-square&logo=vuedotjs&logoColor=white" alt="Vue 3" />
  <img src="https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL 16" />
  <img src="https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white" alt="Docker Compose" />
</p>

<p align="center">
  <a href="#产品能力">产品能力</a> ·
  <a href="#系统架构">系统架构</a> ·
  <a href="#完整-docker-部署">Docker 部署</a> ·
  <a href="#项目文档">项目文档</a>
</p>

![Pip Studio 产品视觉](./frontend/public/portal-assets/cta/cta-studio.png)

## 关于 Pip Studio

Pip Studio 面向个人创作者和小型内容团队。它不是单一 AI 写作工具，也不是只包装模型 API 的工具站，而是围绕 Workspace、平台账号和账号矩阵组织长期内容运营资产。

```text
想法
  -> 灵感 / 选题
  -> 内容创作
  -> 平台适配
  -> 发布准备
  -> 作品管理
  -> 数据复盘
  -> 下一轮策略
```

系统中的账号、灵感、作品、素材、发布包、任务和复盘数据都归属于 Workspace。AI、Agent、Tool 和 Worker 负责增强执行能力，但不替代业务事实。

> 项目当前处于持续开发阶段，尚未发布稳定版本。生产使用前应完成密码替换、网络隔离、数据备份和容量评估。

## 产品能力

| 能力 | 说明 |
| --- | --- |
| 账号与矩阵 | 管理多平台账号、账号定位、内容方向、发布偏好和跨平台账号矩阵 |
| 灵感与热榜 | 聚合平台热榜，支持平台、渠道、行业、时间、热度趋势、收藏和搜索 |
| RSS 订阅 | 支持系统订阅源、参数化订阅、自定义 RSS、OPML 导入和 HTML 转 RSS |
| 多源采集 | 支持 RSS、JSON、HTML、Adapter 四种模式，覆盖文章、社交媒体、图片、音频和视频 |
| AI 创作 | 从想法、热点、链接或素材启动创作，完成内容组织、改写和平台适配 |
| 素材与作品 | 管理上传文件、生成素材、模板、正文版本、作品目录和内容关系 |
| 发布准备 | 通过发布包连接内容、素材、账号和平台，记录草稿、发布尝试与平台回执 |
| 任务与审计 | 使用 Command、Job、Event、Artifact 管理长任务、进度、产物、确认、重试和审计 |
| 复盘与增长 | 沉淀内容表现、复盘结论和下一轮运营建议 |

## 系统架构

Pip Studio 采用模块化单体架构。前端在 Docker 构建阶段编译后写入 Spring Boot 静态资源目录，生产运行时由同一个 `pip-studio` 容器提供 Web 页面和后端 API。这是当前系统架构的部署边界，并不是缺少前端容器。

```mermaid
flowchart LR
  User["创作者 / 内容团队"] --> App["Pip Studio Web 容器"]
  App --> Modules["账号 / 灵感 / 内容 / 素材 / 发布 / 复盘"]
  App --> Execution["Command / Job / Event / Artifact"]
  Modules --> PostgreSQL[(PostgreSQL)]
  Modules --> Redis[(Redis)]
  Modules --> MinIO[(MinIO)]
  Modules --> RSSHub["RSSHub"]
  Modules --> RSSBridge["RSS-Bridge"]
  Modules --> Workers["Feedparser / Readability / Trafilatura / Browser"]
  Modules --> Providers["模型 API / 内容平台 / 热点来源"]
```

### 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | Vue 3、TypeScript、Vite、Vue Router、Pinia、Tailwind CSS、Tiptap、GSAP |
| 后端 | Java 21、Spring Boot 3.5、Maven、MyBatis-Plus、Sa-Token |
| 数据 | PostgreSQL 16、pgvector、Redis 7、Redisson、MinIO |
| 热点采集 | ROME、Jsoup、RSSHub、RSS-Bridge、JSON/HTML/Adapter 采集器 |
| 内容解析 | Feedparser、Mozilla Readability、Trafilatura、Playwright |
| 部署 | Docker、Docker Compose、Spring Boot Web 容器 |

## 完整 Docker 部署

### 部署范围

运行环境由 [`docker/docker-compose.yml`](./docker/docker-compose.yml) 统一管理，不使用 `.env` 文件，也不要求在宿主机安装 JDK、Maven、Node.js、npm、PostgreSQL、Redis 或 MinIO。该 Compose 提供两个入口：

| 入口 | 命令 | 适用场景 |
| --- | --- | --- |
| 依赖服务 | `docker compose -f docker/docker-compose.yml up -d` | IDEA 本地开发；启动全部中间件、RSS 扩展和正文解析 Worker |
| 完整应用 | `docker compose -f docker/docker-compose.yml --profile app up -d` | 前后端、数据库、中间件和扩展服务全部容器化部署 |

默认入口已经包含全部热点依赖；`app` 只额外启动 `pip-studio` 产品容器。IDEA 已启动 Spring Boot 时不要使用 `app` 入口。

宿主机只需要：

- Git
- Docker 24+
- Docker Compose v2
- 能够拉取基础镜像和 Maven、npm 依赖的网络

两个入口包含的服务如下：

| 容器 | 类型 | 作用 | 启用入口 |
| --- | --- | --- | --- |
| `pip-studio-postgres` | 中间件 | PostgreSQL 16、pgvector、热点观测和全部业务事实 | 依赖服务 / `app` |
| `pip-studio-database-init` | 初始化任务 | 按固定顺序执行全部 Schema、初始化数据和热点渠道目录 | 依赖服务 / `app`，成功后退出 |
| `pip-studio-redis` | 中间件 | 登录会话、缓存、锁、限流、队列和 RSSHub 缓存 | 依赖服务 / `app` |
| `pip-studio-minio` | 中间件 | 文件、媒体、正文对象和失败证据存储 | 依赖服务 / `app` |
| `pip-studio-minio-init` | 初始化任务 | 创建 `pip-studio` Bucket 并配置开发默认访问策略 | 依赖服务 / `app`，成功后退出 |
| `pip-studio-rsshub` | RSS 扩展 | RSSHub 官方路由型订阅源 | 依赖服务 / `app` |
| `pip-studio-rss-bridge` | RSS 扩展 | 将部分网页和平台桥接为 RSS | 依赖服务 / `app` |
| `pip-studio-feedparser-worker` | 解析 Worker | 兼容 ROME 无法正确解析的异常 Feed | 依赖服务 / `app` |
| `pip-studio-readability-worker` | 解析 Worker | 使用 Mozilla Readability 提取文章正文 | 依赖服务 / `app` |
| `pip-studio-trafilatura-worker` | 解析 Worker | 在正文质量不足时提供第二层抽取 | 依赖服务 / `app` |
| `pip-studio-browser-worker` | 浏览器 Worker | 使用 Playwright 处理动态网页、媒体和最终正文降级 | 依赖服务 / `app` |
| `pip-studio` | 产品服务 | Docker 内构建 Vue 前端和 Spring Boot 后端，统一提供页面与 API | `app` |

### 1. 获取代码

```bash
git clone https://github.com/Josian-code/pip-studio-java.git
cd pip-studio-java
```

### 2. 修改部署配置

部署前直接编辑 [`docker/docker-compose.yml`](./docker/docker-compose.yml)。所有配置都在 Compose 中维护，不创建 `.env`、`.env.production` 或其他环境变量文件。

至少修改所有带 `change_me` 的值：

| 配置 | 必须同步修改的位置 |
| --- | --- |
| PostgreSQL 密码 | `postgres.POSTGRES_PASSWORD`、`database-init.PGPASSWORD`、`pip-studio.DB_PASSWORD` |
| Redis 密码 | `redis.command`、`rsshub.REDIS_URL`、`pip-studio.REDIS_PASSWORD`、`pip-studio.SPRING_DATA_REDIS_PASSWORD` |
| MinIO 密码 | `minio.MINIO_ROOT_PASSWORD`、`minio-init.MINIO_ROOT_PASSWORD`、`pip-studio.MINIO_SECRET_KEY` |
| Feedparser Token | `feedparser-worker.PIP_FEEDPARSER_AUTH_TOKEN`、`pip-studio.HOTSPOT_FEEDPARSER_WORKER_AUTH_TOKEN` |
| Readability Token | `readability-worker.PIP_READABILITY_AUTH_TOKEN`、`pip-studio.HOTSPOT_READABILITY_WORKER_AUTH_TOKEN` |
| Trafilatura Token | `trafilatura-worker.PIP_TRAFILATURA_AUTH_TOKEN`、`pip-studio.HOTSPOT_TRAFILATURA_WORKER_AUTH_TOKEN` |
| Browser Token | `browser-worker.PIP_BROWSER_AUTH_TOKEN`、`pip-studio.HOTSPOT_BROWSER_WORKER_AUTH_TOKEN` |

还需要按部署环境确认：

| 配置 | 修改原则 |
| --- | --- |
| `MINIO_PUBLIC_ENDPOINT` | 改为浏览器能够访问的对象存储域名或服务器 IP，不能使用 Docker 内部服务名 |
| `HOTSPOT_FETCH_PROXY_HOST/PORT` | 当前模板使用宿主机 `7890` 代理；无代理时清空主机、把端口改为 `0`，并关闭 `HOTSPOT_FETCH_ALLOW_FAKE_IP_NETWORK` |
| RSSHub `PROXY_URI` | 此处设置容器可达的出口代理地址，HTTP 和 HTTPS 工具共用这个值。直连时将地址设为 `""` |
| `RSSBRIDGE_PROXY_URL` | 当前模板使用 `http://host.docker.internal:7890`；无代理时清空 |
| `PIP_BROWSER_PROXY_SERVER` | Browser Worker 的页面出网代理；无代理时清空并关闭 `PIP_BROWSER_ALLOW_FAKE_IP_NETWORK` |
| `PLAYWRIGHT_BASE_IMAGE` | 默认使用微软 Playwright 镜像代理；能直连 MCR 时可改为 `mcr.microsoft.com/playwright:v1.61.1-noble` |
| `HOTSPOT_WEBSUB_*` | 只有具备公网 HTTPS 回调域名和签名主密钥时才开启 WebSub |
| `PIP_STUDIO_ID_WORKER_ID` | 单机保持 `1`；多实例部署时每个应用实例必须唯一 |

**X 用户时间线：** 在 User timeline 只填公开账号的用户名，无需个人 Cookie。预览和后续采集优先使用官方 RSSHub；基础时间线返回 503 或没有帖子时，后端用该用户名请求FxTwitter 的公开 RSS，不会转发登录信息。上游限流或暂不可用时仍可保存订阅，后台按采集计划重试。自定义筛选不走镜像。

可以先定位所有必须替换的默认值：

```bash
rg -n "change_me|MINIO_PUBLIC_ENDPOINT|HOTSPOT_FETCH_PROXY|RSSBRIDGE_PROXY" docker/docker-compose.yml
```

### 3. 构建全部镜像

```bash
docker compose -f docker/docker-compose.yml --profile app build
```

构建过程包括：

1. Node.js 容器执行 `npm ci` 和 Vue/Vite 生产构建。
2. Maven 容器使用 Java 21 编译 Spring Boot，并把前端产物打入 JAR。
3. 构建 Feedparser、Readability、Trafilatura 和 Browser Worker 镜像。

RSSHub 和 RSS-Bridge 直接拉取固定摘要的官方镜像，不参与构建。RSSHub 只提供上游路由：X 用户时间线不带项目原有的公开嵌入兜底，旧渠道「微博要闻」的 `/weibo/search/news` 不再提供（不同于微博热搜）。

首次构建需要下载基础镜像、前端依赖和 Maven 依赖，耗时取决于网络和 Docker 缓存。

### 4. 启动完整系统

```bash
docker compose -f docker/docker-compose.yml --profile app up -d
```

首次启动顺序：

```text
PostgreSQL / Redis / MinIO
  -> 数据库与 Bucket 初始化
  -> RSSHub / RSS-Bridge / 四个 Worker
  -> Pip Studio
```

`app` 档位会激活 Feedparser、Trafilatura 和产品容器；`pip-studio` 会等待数据库脚本执行成功、Bucket 创建成功以及全部扩展服务健康后再启动。

### 5. 查看数据库初始化

首次初始化会导入平台、Logo、热榜渠道、固定 RSS 渠道、参数化订阅模板、行业和其他业务种子，数据量较大，应先确认初始化任务正常结束：

```bash
docker compose -f docker/docker-compose.yml logs -f database-init
```

看到下面的日志后按 `Ctrl+C` 退出日志跟踪：

```text
Pip Studio database initialization completed.
```

初始化顺序固定为：

```text
各业务模块 01_schema.sql
  -> inspiration/01_schema.sql
  -> 各业务模块 02_init_data.sql
  -> inspiration/02_platform.sql
  -> inspiration/03_platform_logo.sql
  -> inspiration/04_channel_hotlist.sql
  -> inspiration/05_channel_subscription.sql
  -> inspiration/06_channel_template.sql
  -> inspiration/07_init_data.sql
```

灵感模块保持原有的平台、Logo、热榜渠道、固定订阅渠道、渠道模板和核心初始化文件拆分；其他模块只维护 Schema 和初始化数据两份 SQL。

`pip-studio-database-init-state` Volume 保存完成标记，后续执行 `docker compose up -d` 不会再次重建热点表。

### 6. 检查服务状态

```bash
docker compose -f docker/docker-compose.yml --profile app ps
docker compose -f docker/docker-compose.yml --profile app logs --tail=200 pip-studio
curl http://localhost:19091/pip/actuator/health
```

常驻服务应为 `Up` 或 `healthy`，两个初始化容器应为 `Exited (0)`。

### 7. 访问系统

| 服务 | 地址 | 暴露范围 |
| --- | --- | --- |
| Pip Studio | `http://localhost:19091/pip/` | 对外提供产品页面和 API |
| PostgreSQL | `localhost:15432` | 宿主机运维和调试 |
| Redis | `localhost:16379` | 宿主机运维和调试 |
| MinIO API | `http://localhost:19000` | 对象访问和 SDK |
| MinIO Console | `http://localhost:19001` | 对象存储管理 |
| RSSHub | `http://127.0.0.1:1200` | 仅宿主机调试，应用走 Docker 内网 |
| RSS-Bridge | `http://127.0.0.1:3000` | 仅宿主机调试，应用走 Docker 内网 |
| Feedparser Worker | `http://127.0.0.1:19092` | 仅宿主机调试 |
| Readability Worker | `http://127.0.0.1:19093` | 仅宿主机调试 |
| Trafilatura Worker | `http://127.0.0.1:19094` | 仅宿主机调试 |
| Browser Worker | `http://127.0.0.1:19095` | 仅宿主机调试 |

生产环境应只向公网开放网关后的 Pip Studio 和必要的 MinIO 公共访问地址。PostgreSQL、Redis、Worker、RSSHub 和 RSS-Bridge 不应直接暴露到公网。

### IDEA 本地开发

IDEA 运行 Spring Boot 时只启动依赖服务，不启动 `pip-studio` 容器：

| 模式 | Docker 命令 | IDEA Active Profiles |
| --- | --- | --- |
| 本地开发 | `docker compose -f docker/docker-compose.yml up -d` | `dev` |

本地开发配置统一启用 Feedparser、Readability、Trafilatura 和 Browser；ROME、Jsoup 仍作为应用内置降级链使用。

账号连接密钥需要额外的存储加密密钥。`dev` 从项目工作目录读取 `.local/credential-encryption.properties`（已加入 Git 忽略），配置 `pip-studio.credential-encryption.active-key-id` 和对应的 `pip-studio.credential-encryption.keys.<id>`；值为 Base64 编码的 32 字节随机密钥。也可通过 `ACCOUNT_CREDENTIAL_ACTIVE_KEY_ID` 与 `ACCOUNT_CREDENTIAL_KEY_V1/V2` 注入。配置后重新运行 IDEA 的 `PipStudioApplication`；文件权限应为 `600`，随本地数据库安全备份，已有密钥不可删除或重新生成，否则旧凭据无法解密。该文件只用于本地开发，生产环境仍使用外置密钥配置。

已有开发环境若是通过 `docker/*/docker-compose.yml` 分别启动的，不要用统一 Compose 替换正在使用的 PostgreSQL、Redis 或 MinIO 容器；只通过对应 Worker 的独立 Compose 增减服务。

## Docker 运维

### 查看日志

```bash
docker compose -f docker/docker-compose.yml --profile app logs -f pip-studio
docker compose -f docker/docker-compose.yml logs -f rsshub rss-bridge
docker compose -f docker/docker-compose.yml logs -f feedparser-worker readability-worker trafilatura-worker browser-worker
```

### 重启服务

```bash
docker compose -f docker/docker-compose.yml --profile app restart pip-studio
docker compose -f docker/docker-compose.yml restart rsshub rss-bridge feedparser-worker readability-worker trafilatura-worker browser-worker
```

### 更新代码并重新部署

```bash
git pull
docker compose -f docker/docker-compose.yml --profile app build
docker compose -f docker/docker-compose.yml --profile app up -d
```

数据库初始化完成标记会保留。代码升级涉及表结构变化时，应先按版本说明执行对应迁移，不能为了更新镜像直接删除数据库 Volume。

### 停止系统

保留数据停止：

```bash
docker compose -f docker/docker-compose.yml --profile app down
```

彻底删除容器、数据库、Redis、MinIO 和初始化标记：

```bash
docker compose -f docker/docker-compose.yml --profile app down -v
```

> `down -v` 会永久删除当前 Compose 管理的全部业务数据，只能用于确认不再需要数据的开发环境或全量重建场景。

### 重新执行全量数据库初始化

项目尚未上线时，如需完全重建开发数据库：

```bash
docker compose -f docker/docker-compose.yml --profile app down -v
docker compose -f docker/docker-compose.yml --profile app up -d --build
```

该操作会同时清空 PostgreSQL、Redis、MinIO 和数据库初始化标记。

## 项目结构

```text
pip-studio/
├── docker/
│   ├── docker-compose.yml     # 全部依赖和 app 入口
│   ├── app/Dockerfile         # 前端、后端多阶段构建与 Java 21 运行镜像
│   ├── app/settings.xml       # Docker 内 Maven Central 镜像配置
│   ├── app/docker-compose.yml # 仅重建或启动 Pip Studio 应用容器
│   ├── postgres/              # PostgreSQL 扩展初始化
│   ├── redis/                 # Redis 独立调试 Compose
│   ├── minio/                 # MinIO 独立调试 Compose
│   ├── rsshub/                # RSSHub 官方镜像 Compose
│   └── rss-bridge/            # RSS-Bridge 官方镜像 Compose
├── frontend/                  # Vue 3 前端应用
├── src/main/java/             # Spring Boot 后端代码
├── src/main/resources/        # 配置、Mapper、模板和生产静态资源
├── sql/                       # 按业务模块拆分的 Schema 与初始化数据
├── workers/                   # Feed、正文和浏览器解析 Worker
├── tools/                     # 渠道目录生成、校验和维护工具
└── docs/                      # 产品规划、系统架构和研发规范
```

`docker/*/docker-compose.yml` 用于单独维护应用、中间件、RSS 扩展或 Worker。应用独立入口要求依赖服务已加入 `pip-studio-bridge` 网络；完整部署仍只使用 [`docker/docker-compose.yml`](./docker/docker-compose.yml)，不要混合启动多套 Compose。

## 开发验证

后端测试：

```bash
mvn test
```

前端质量检查：

```bash
cd frontend
npm run lint -- --max-warnings 0
npm run stylelint -- --max-warnings 0
npm run test
npm run build
```

Docker 配置检查：

```bash
docker compose -f docker/docker-compose.yml config --quiet
docker compose -f docker/docker-compose.yml --profile app config --quiet
docker build --check -f docker/app/Dockerfile .
```

## 项目文档

- [文档入口](./docs/README.md)
- [产品总规划](./docs/product-planning/01-产品总规划.md)
- [系统架构设计](./docs/product-planning/02-系统架构设计.md)
- [后端开发规范](./docs/product-planning/05-后端开发规范.md)
- [前端开发规范](./docs/product-planning/06-前端开发规范.md)
- [前端 UI 规范](./docs/product-planning/07-前端UI规范.md)
- [热点管理模块功能设计方案](./docs/product-planning/热点管理模块功能设计方案.md)

根目录 README 面向项目使用者，负责产品介绍和完整部署；[`docs/README.md`](./docs/README.md) 是产品设计、系统架构和研发规范的内部文档入口。

## 安全说明

- Compose 中所有 `change_me` 值必须在生产部署前替换，并同步修改调用方与服务端。
- 不要把真实模型 API Key、平台 Cookie、短信密钥、对象存储密钥或 Worker Token 提交到公共仓库。
- `MINIO_PUBLIC_ENDPOINT` 只表达运行时公开地址，数据库只保存 Bucket 和对象存储键。
- Browser Worker、代理和 WebSub 都属于高风险外部网络能力，启用前必须完成内网隔离、鉴权和限流。
- 当前 MinIO 初始化为对象下载设置了公共策略。私有部署应按产品权限模型调整 Bucket 策略或通过受控网关访问。
- 生产环境应在 Pip Studio 前增加 Nginx 或网关，统一处理 HTTPS、域名、请求大小、限流和访问日志。

## 参与开发

提交代码前先阅读 [`docs/README.md`](./docs/README.md)，再根据任务范围阅读产品规划、系统架构以及前后端规范。功能改动应同步维护代码、测试、SQL 和实现文档。

## License

当前仓库尚未包含 `LICENSE` 文件。正式对外开放复制、修改和分发权限前，需要先确定并补充明确的开源许可证。
