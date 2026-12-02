<p align="center">
  <img src="./frontend/public/brand-assets/pip-brand-icon.png" alt="Pip Studio" width="96" height="96" />
</p>

<h1 align="center">Pip Studio</h1>

<p align="center"><strong>面向个人创作者与小型内容团队的自媒体创作和运营工作台</strong></p>

<p align="center">从热点与订阅中发现选题，用 AI 或手工方式创作图文和图片，管理作品与素材，并将确认后的内容保存到微信公众号草稿箱。</p>

<p align="center"><a href="./README.en.md">English</a> · <a href="./docker/README.md">部署指南</a> · <a href="./docs/README.md">产品与架构文档</a></p>

![Pip Studio 内容创作工作台](./frontend/public/portal-assets/cta/cta-studio.webp)

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 3.5" />
  <img src="https://img.shields.io/badge/Vue-3-42B883?style=flat-square&logo=vuedotjs&logoColor=white" alt="Vue 3" />
  <img src="https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL 16" />
  <img src="https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white" alt="Docker Compose" />
</p>

> **项目状态**　Pip Studio 正在持续开发。本文按仓库当前代码和 Compose 部署方式说明已实现的用户路径。正在规划或只提供入口占位的功能会单独标注。发布前请确认许可证、源码完整性和部署安全设置。

> **语言说明**　README 和部署指南提供中英文版本；当前创作者工作台界面以简体中文为主，尚未提供完整英文界面。

## 目录

- [Pip Studio 是什么](#pip-studio-是什么)
- [适合哪些人](#适合哪些人)
- [当前能做什么](#当前能做什么)
- [功能边界](#功能边界)
- [快速部署](#快速部署)
- [第一次使用](#第一次使用)
- [日常使用](#日常使用)
- [系统架构](#系统架构)
- [安全与数据](#安全与数据)
- [参与开发](#参与开发)
- [开源许可](#开源许可)

## Pip Studio 是什么

做自媒体通常要在热点网站、订阅阅读器、文档、图片工具、平台后台和任务记录之间来回切换。Pip Studio 把这些环节放进同一个可自托管工作区：

```text
热点、订阅源、链接或资料
          ↓
    选择创作方向
          ↓
  AI 辅助创作或手工编辑
          ↓
   保存作品和内容版本
          ↓
   检查并确认发布包
          ↓
微信公众号草稿箱 / 后续平台适配
```

它不是一个只负责生成文本的聊天页面。一个工作空间可以保存账号资料、灵感来源、创作 Brief、作品版本、图片素材、任务进度、发布包和平台回执。创作来源和最终作品分开记录，生成内容可继续编辑，异步动作有任务状态和执行记录。

### 先理解三个概念

| 概念 | 在 Pip Studio 中的含义 |
| --- | --- |
| **Workspace（工作空间）** | 个人工作室或团队的业务边界。注册后会为用户初始化默认工作空间，作品、账号配置、素材和任务都按工作空间归属。 |
| **作品（Work）** | 可继续编辑和管理的内容资产。文章和图片作品可以保存、修改并查看对应版本。 |
| **发布包（Publish package）** | 交付到特定平台账号和场景的内容快照。发送前可预览、检查和确认，发送结果会形成发布尝试记录。 |

### 它如何使用 AI

Pip Studio 提供创作流程、内容上下文和可追踪的业务记录。用户自己选择并配置模型服务。模型调用、平台连接、素材存储和任务执行是不同环节：

- 没有模型 API 配置时，仍可使用独立创作和手动编辑流程。
- 要使用生成、改写或部分图片能力，需要在工作空间里配置对应类型的模型，并由用户自行承担服务商费用与使用条款。
- 模型能否访问取决于部署服务器的网络、服务商区域和账号授权。
- 连接模型不等于连接发布账号，两种凭据需要分别管理。

## 适合哪些人

- 独立创作者，希望把想法、热点和历史作品逐步整理成可复用的内容。
- 个人 IP 运营者，需要管理账号资料、内容偏好、图文作品和发布准备。
- 小型内容团队，希望让内容、素材和任务归属于一个有成员边界的工作空间。
- 想自托管创作工具的开发者，希望检查、扩展或部署自己的工作流。

如果你只需要一次性的聊天生成，Pip Studio 的工作空间、内容和任务管理可能会显得比较重。如果你希望完整的多平台无人值守分发、视频剪辑流水线或成熟的经营分析，目前仓库不应被理解为已经交付了这些能力。

## 当前能做什么

下表区分可走通的产品链路和规划方向。具体平台权限、外部服务稳定性和模型能力仍取决于部署环境与账号。

| 领域 | 当前代码提供的工作流 |
| --- | --- |
| **工作空间与账户** | 注册与登录、用户资料、默认工作空间、工作空间范围的数据与操作。 |
| **灵感与热点** | 浏览已配置渠道的热点和订阅内容、收藏或选择来源进入创作；支持多种采集来源与正文解析服务。 |
| **订阅管理** | 查看订阅内容、管理自定义订阅，以及通过 OPML 导入订阅列表。订阅抓取取决于来源网站、代理和上游服务可用性。 |
| **AI 创作入口** | 根据入口创建图文或图片创作条件。创作方式包括灵感创作、爆款复刻、上传资料驱动的内容创作、独立创作。 |
| **图文工作区** | 编辑公众号文章、管理文章正文与版本，应用模板和素材，并保存为作品。 |
| **图片工作区** | 整理图片或公众号贴图，配置图片画布与数量；连接图片模型后可进行图像生成。 |
| **素材与模板** | 管理上传文件、创作素材、模板和相关资源。对象文件保存在 MinIO，业务归属和元数据保存在后端。 |
| **账号配置** | 管理工作空间内的平台账号、账号画像、创作默认值和已实现的连接凭据。账号目录中出现某个平台，不代表该平台已有可用发布适配器。 |
| **公众号草稿投递** | 已实现的微信适配器可把文章或 `newspic` 图片内容提交为微信公众号草稿，并记录平台返回结果。 |
| **任务与审计** | 对需要后台执行的操作记录 Command、Job、事件和产物，支持在任务页面查看执行状态。 |
| **系统管理** | 管理端源码提供平台、频道、热点采集和系统配置等后台页面与 API。管理前端需要单独构建和部署。 |

### 四种创作方式

| 方式 | 适用输入 | 典型用法 |
| --- | --- | --- |
| **灵感创作** | 热点、订阅条目或已选择的选题方向 | 选一个灵感作为本次创作来源，补充自己的角度，再进入创作工作区。 |
| **爆款复刻** | 用户提供的公开文章链接 | 读取可获取的页面内容，分析结构并形成新的创作方向。结果取决于来源站点可访问性。 |
| **内容创作** | 用户上传的文字、图片、文档或音视频资料 | 把资料作为事实依据、案例或视觉参考，然后进行生成或编辑。支持格式与大小以界面和服务端校验为准。 |
| **独立创作** | 空白工作区，想法可选 | 直接进入编辑器。可以手工写作，不要求先配置模型或填写灵感来源。 |

## 功能边界

功能规划、页面入口和已能实际交付的服务能力不是同一件事。部署前请按以下边界安排预期：

| 功能 | 当前状态 |
| --- | --- |
| 图文文章与图片内容工作区 | 已有可保存、编辑的工作流 |
| 微信公众号文章草稿 | 有平台连接配置并可由适配器创建草稿 |
| 微信 `newspic` 图片草稿 | 有图片内容和草稿创建适配器 |
| 热点与 RSS 内容 | 有采集与订阅代码路径，但来源是否可用取决于上游和网络 |
| OpenAI 兼容及其他模型服务 | 配置目录覆盖多个服务；可用模型、接口格式和地区限制需在部署时验证 |
| 其他社交平台 | 账号目录和设计文档中有更多平台方向，不等于已通过真实账号投递验收 |
| 视频、音频生成与成品工作区 | 当前不是完整生产链路，界面中的相关入口可能显示待接入 |
| 跨平台数据分析和自动运营 | 属于产品长期方向，不能据此承诺已有完整数据消费者 |
| 微信公众号公开发布 | 当前适配器创建草稿，发布人应在微信公众号平台检查草稿并自行完成发布 |

产品设计和系统边界详见[产品总规划](./docs/product-planning/01-产品总规划.md)和[系统架构设计](./docs/product-planning/02-系统架构设计.md)。两份文件记录目标架构和演进边界，其中的目标能力不自动代表本版本已实现。

## 快速部署

完整的双语部署手册位于 [`docker/README.md`](./docker/README.md) 和 [`docker/README.en.md`](./docker/README.en.md)。下面是首次部署的核心路径。

### 部署要求

- Git
- Docker Engine，或已运行的 Docker Desktop
- Docker Compose v2 插件，可执行 `docker compose`
- 可拉取 Docker 镜像、npm 和 Maven 依赖的网络
- 足够的磁盘、内存和 CPU。Browser Worker 会运行 Chromium，生产资源应按并发量和媒体存储增长情况自行评估

仓库默认 Compose 面向单机部署。宿主机不需要安装 Java、Maven、Node.js、PostgreSQL、Redis 或 MinIO。

### 1. 获取源码

```bash
git clone https://github.com/Josian-code/pip-studio-java.git
cd pip-studio-java
```

准备发布的版本请使用项目公布的发行分支或 tag。尚未发布正式版本时，克隆默认分支。

### 2. 检查和修改部署配置

Compose 使用仓库内的 [`docker/docker-compose.yml`](./docker/docker-compose.yml)，不从 `.env` 文件读取配置。先列出必须处理的值：

```bash
rg -n "change[_-]me|host.docker.internal|MINIO_PUBLIC_ENDPOINT" docker/docker-compose.yml
```

为 PostgreSQL、Redis、MinIO 和四个 Worker 设置独立的随机强密码或 Token。相同凭据在所有相关服务中必须完全一致。可用下列命令生成随机值，再分别放入 Compose 对应项：

```bash
openssl rand -hex 32
```

| 凭据 | 必须同步的服务 |
| --- | --- |
| PostgreSQL | `postgres.POSTGRES_PASSWORD`、`database-init.PGPASSWORD`、`pip-studio.DB_PASSWORD` |
| Redis | `redis.command`、`rsshub.REDIS_URL`、`pip-studio.REDIS_PASSWORD`、`pip-studio.SPRING_DATA_REDIS_PASSWORD` |
| MinIO | `minio.MINIO_ROOT_PASSWORD`、`minio-init.MINIO_ROOT_PASSWORD`、`pip-studio.MINIO_SECRET_KEY` |
| Feedparser Worker | `feedparser-worker.PIP_FEEDPARSER_AUTH_TOKEN`、`pip-studio.HOTSPOT_FEEDPARSER_WORKER_AUTH_TOKEN` |
| Readability Worker | `readability-worker.PIP_READABILITY_AUTH_TOKEN`、`pip-studio.HOTSPOT_READABILITY_WORKER_AUTH_TOKEN` |
| Trafilatura Worker | `trafilatura-worker.PIP_TRAFILATURA_AUTH_TOKEN`、`pip-studio.HOTSPOT_TRAFILATURA_WORKER_AUTH_TOKEN` |
| Browser Worker | `browser-worker.PIP_BROWSER_AUTH_TOKEN`、`pip-studio.HOTSPOT_BROWSER_WORKER_AUTH_TOKEN` |

再核对外部地址和网络环境：

| 配置 | 如何设置 |
| --- | --- |
| `MINIO_PUBLIC_ENDPOINT` | 浏览器访问对象存储的 URL。本机开发可用 `http://localhost:19000`。服务器部署要换成浏览器可访问的域名或服务器地址，最好通过 HTTPS 网关提供。 |
| `HOTSPOT_FETCH_PROXY_HOST` / `HOTSPOT_FETCH_PROXY_PORT` | Spring Boot 服务访问外部热点和订阅源的出口代理。当前模板默认访问 Docker 宿主机 `7890` 端口。 |
| `RSSHub.PROXY_URI` | RSSHub 容器访问上游平台的代理。 |
| `RSSBRIDGE_PROXY_URL` | RSS-Bridge 容器访问上游页面的代理。 |
| `PIP_BROWSER_PROXY_SERVER` | Browser Worker 中 Chromium 加载动态页面时使用的代理。 |
| `HOTSPOT_FETCH_ALLOW_FAKE_IP_NETWORK` / `PIP_BROWSER_ALLOW_FAKE_IP_NETWORK` | 只有可信代理明确采用 fake-IP/TUN 网段时才启用。改为直连时应关闭。 |
| `HOTSPOT_WEBSUB_ENABLED` | 只有已有公网 HTTPS 回调域名、回调密钥和正确网关转发时才开启。默认关闭。 |

没有本机或容器可达的代理服务时，按部署指南清空对应代理地址、关闭相关 fake-IP 设置。只把代理地址留空而保留错误的 fake-IP 选项，可能导致部分外部抓取失败。

### 3. 保护服务器上的服务端口

完整 Compose 中，`pip-studio` 的宿主机端口 `19091` 和 MinIO API 的 `19000` 默认映射到所有宿主机网卡。PostgreSQL、Redis、MinIO Console、RSSHub、RSS-Bridge 和 Worker 端口只绑定本机回环地址。

- 在个人电脑上本机测试时，打开 `http://localhost:19091/pip/`。
- 在有公网 IP 的服务器上，不要未经审查就开放 `19091` 或 `19000` 到公网。
- 服务器部署应在网关后配置 TLS、域名、访问限制、代理超时和上传大小，并将数据库、Redis、Worker 和 MinIO 管理端口留在可信网络内。
- MinIO 初始化服务默认设置了匿名下载策略。生产部署前应检查并改成符合业务权限要求的对象访问策略。

公网和持久化的详细部署步骤见[部署指南](./docker/README.md)。

### 4. 校验、构建和启动

在仓库根目录执行：

```bash
docker compose -f docker/docker-compose.yml config --quiet
docker compose -f docker/docker-compose.yml --profile app config --quiet
docker compose -f docker/docker-compose.yml --profile app up -d --build
docker compose -f docker/docker-compose.yml --profile app ps -a
```

第一次构建会拉取基础镜像、下载 npm 和 Maven 依赖、构建前端与后端镜像，耗时取决于网络和机器资源。

正常首次启动顺序如下：

```text
PostgreSQL / Redis / MinIO 健康
          ↓
数据库 Schema 与种子数据初始化、MinIO Bucket 初始化
          ↓
RSSHub / RSS-Bridge / 四个采集 Worker
          ↓
Pip Studio 应用启动
```

初始化任务成功后以退出码 `0` 结束，这是预期状态。数据库初始化日志可以这样检查：

```bash
docker compose -f docker/docker-compose.yml logs --tail=200 database-init minio-init
docker compose -f docker/docker-compose.yml --profile app logs --tail=200 pip-studio
```

应用健康检查地址：

```bash
curl http://localhost:19091/pip/actuator/health
```

当 `pip-studio` 显示为 `healthy` 后，访问 [http://localhost:19091/pip/](http://localhost:19091/pip/)。

> **重要**　数据库初始化只适用于全新数据卷。`sql/inspiration/01_schema.sql` 等 Schema 文件含建表和重建逻辑。不要在已有生产数据上手工重新执行 Schema SQL，也不要为更新版本删除数据库 Volume。

## 第一次使用

### 1. 注册并登录

在门户打开注册窗口，创建用户后再登录。注册成功后回到登录表单，使用刚才的账号登录。新账号会获得自己的默认工作空间。

当前前端注册校验要求：

- 用户名或邮箱形式的账号长度为 3 至 64 个字符，不能带空格。
- 密码长度为 8 至 32 个字符，并同时包含大写字母、小写字母、数字和特殊符号。

忘记密码、邮箱验证或企业单点登录能力以实际部署版本为准。

### 2. 先保存一份不依赖模型的作品

登录后：

1. 打开左侧 **Ai创作**。
2. 选择 **图文** 或 **生图**。
3. 选择 **独立创作**。
4. 在空白工作区手工编辑内容。
5. 保存作品，再从左侧 **作品** 查找和继续编辑。

该流程用于检查登录、工作空间、应用数据库和静态资源是否正常，不需要填写模型 API Key，也不需要先绑定公众号。

### 3. 配置模型，让 AI 参与创作

模型配置按工作空间维护：

1. 打开用户菜单中的 **模型配置**。
2. 为文本或图片模型选择实际可用的服务商。
3. 填写服务商要求的 API Endpoint、模型标识和密钥。
4. 保存配置后返回创作页，运行一个小任务验证网络、权限、额度和模型兼容性。

仓库内置了多个服务商配置模板和自定义 OpenAI 兼容配置。预填模型名是模板默认值，模型厂商可能更改接口和模型清单。配置前请在服务商控制台核对 Base URL、可用模型、密钥权限、区域和费用。SQL 种子中的 `api.example.invalid` 模型是占位配置，不是可直接调用的云端服务。

### 4. 从灵感开始

1. 打开左侧 **灵感**。
2. 选择一个可用热点、订阅条目或来源。
3. 打开创作入口并选择输出形式。
4. 查看已采用的来源和创作条件，补充自己的角度。
5. 进入创作工作区，生成或手工编辑。
6. 检查和保存最终作品。

部分来源需要通过 RSSHub、RSS-Bridge、代理或解析 Worker 获取。服务健康只说明采集容器能运行，不代表每个上游平台都始终可访问。遵守来源网站条款、版权和个人信息要求。

### 5. 添加公众号账号并创建草稿

这是可选步骤，没有真实公众号时可以跳过。

1. 打开 **社交媒体**，添加工作空间的平台账号并选择微信公众号。
2. 账号管理员在微信公众号管理后台获取 `AppID` 和 `AppSecret`，填写账号标识与连接凭据。
3. 保存后按账号设置页提供的方式检查连接状态。
4. 在 Ai创作中选择公众号账号、公众号文章或 `newspic` 场景，并完成内容和素材。
5. 打开发布准备，核对目标账号、标题、摘要、封面、正文或图片。
6. 查看最终预览，确认发送到微信公众号草稿箱。
7. 到微信公众号后台检查草稿内容。公开发布由账号运营者在微信侧完成。

不要把 AppSecret 放在文章、Prompt、普通资料或截图里。应用部署者须预先配置凭据加密密钥，见[账号凭据加密密钥](./docker/README.md#账号凭据加密密钥)。

## 日常使用

### 从空白想法开始

使用 **独立创作** 时，可以先手工搭建草稿，再使用已配置的模型做生成、补写、改写或素材准备。创作想法是可选上下文，不是创建空白作品的前置条件。作品保存后仍可返回修改。

### 从公开链接进行复刻

选择 **爆款复刻**，粘贴希望研究的页面链接。系统能否读取取决于链接是否公开可访问、来源页结构、反爬策略和部署代理。请将复刻结果视为原创写作的参考，不要原样复制受版权保护的内容，也不要把 AI 的归纳当成来源事实。

### 用已有资料做内容创作

选择 **内容创作** 并上传资料，按表单为资料指定用途。当前界面支持多种文字、图片、Office 文档、PDF 和媒体来源格式，实际大小限制由上传场景与服务端配置共同决定。上传素材进入当前工作空间，使用前检查来源授权、个人信息和保留需求。

### 管理作品、素材和任务

- **作品** 用于查看文章和图片作品，继续编辑或整理版本。
- **素材** 用于管理上传和生成的媒体、模板及其他可复用资产。
- **运营 / 任务** 用于查看异步创作、图片处理和发布相关任务状态与执行记录。
- **社交媒体** 用于管理账号资料、画像、偏好和平台连接。
- **用户菜单中的模型配置** 用于配置当前工作空间使用的文本和图像模型。

导航中还包含 GEO、AI工具等入口。目录中收录外部工具或产品页面，不表示 Pip Studio 内置、托管或验证了这些第三方服务。

## 系统架构

Pip Studio 以模块化单体维护业务规则和数据边界，外部采集与解析能力以独立 Worker 部署。单机 Compose 将创作者前端静态产物打入 Spring Boot JAR，同一个 Web 服务在配置的 context path 下提供静态资源和 API。

```mermaid
flowchart TB
  Creator["创作者浏览器"] --> Gateway["可选 HTTPS 网关 / 反向代理"]
  Gateway --> Web["Pip Studio Spring Boot Web"]
  Web --> U["user / workspace / account"]
  Web --> I["inspiration / content / material"]
  Web --> E["execution / publish / operation"]
  Web --> AI["ai / tool / agent"]
  U --> PG[("PostgreSQL")]
  I --> PG
  E --> PG
  AI --> PG
  Web --> Redis[("Redis · 会话、缓存、锁、队列")]
  Web --> MinIO[("MinIO · 图片、文件、任务产物")]
  Web --> Sources["RSSHub / RSS-Bridge"]
  Web --> Workers["Feedparser / Readability / Trafilatura / Browser"]
  Web --> Models["用户配置的模型 API"]
  Web --> WeChat["微信公众号草稿 API"]
```

### 从一次创作请求看执行链路

1. 用户从灵感、资料、链接或独立创作创建条件。来源、账号画像和本次目标进入工作空间上下文。
2. 需要后台执行时，业务请求形成 `Command` 和 `Job`，由后端任务服务处理。
3. `JobEvent` 记录状态变化与进度，`JobArtifact` 索引文件和执行产物。任务事实保存在后端，浏览器负责展示和操作。
4. 生成或手工编辑结果保存为作品和内容版本。复用的图片、文件和模板归入素材模块。
5. 发布准备为目标账号和场景生成版本化 `PublishPackage`。发送前执行校验并等待用户确认。
6. `PublishAdapter` 根据已经实现的平台能力执行交付。每次平台动作形成独立 `PublishAttempt` 并记录返回结果。创建草稿不代表最终公开发布。

### 模块职责

| 业务模块 | 负责的数据或职责 |
| --- | --- |
| `user` / `workspace` | 登录身份、成员、默认空间、Workspace 资产边界和权限。 |
| `account` | 平台目录、Workspace 账号、账号画像、内容默认和加密凭据。 |
| `inspiration` | 热点、内容来源、渠道、订阅和灵感采用。 |
| `content` | 创作 Brief、文章、图片作品、正文、编辑状态和版本。 |
| `material` | 上传文件、图片、模板、对象存储元数据和素材引用。 |
| `execution` | Command、确认记录、Job、事件、产物、重试和后台执行。 |
| `publish` | 发布计划、版本化发布包、适配器、发布尝试和回执。 |
| `ai` / `agent` / `tool` | Workspace 模型配置、智能协作、工具定义与执行边界。 |
| `operation` / `billing` / `audit` | 运营记录、额度与用量、安全审计。 |
| `external` | 模型、平台、热点来源及其他外部服务客户端。 |

### 数据存储

| 数据 | 主要存储 | 用途 |
| --- | --- | --- |
| 用户、工作空间、账号、作品、版本、任务、发布尝试 | PostgreSQL | 持久化业务事实及其归属关系。 |
| 登录会话、热点缓存、分布式协调数据 | Redis | 缓存、锁、并发控制和任务基础设施。 |
| 图片、上传文件、封面和任务产物 | MinIO | 持久化二进制文件与对象元数据引用。 |
| 前端静态文件 | Spring Boot JAR 的 static 目录 | 同一 Web 入口提供前端与 API。 |

Redis 不是业务数据的唯一事实源，MinIO 对象 key 不能替代数据库中的素材与权限记录，本地磁盘路径也不能代替工作空间的资产归属。

### 部署形态

- **默认部署**　Docker Compose 单机运行 PostgreSQL、Redis、MinIO、采集服务和 Pip Studio。
- **本地开发**　Compose 启动依赖，由 IDEA 以 `dev` profile 运行 Spring Boot，并用 Vite 提供前端热更新。
- **管理后台**　`web-admin/` 使用独立 pnpm 工作区构建，默认应用镜像不会自动构建或包含其静态文件。
- **多实例**　架构使用 Redis、数据库租约和实例标识支持共享资源场景，但当前 Compose 是单机模板。多实例需要独立规划数据库、Redis、对象存储、网关、Worker 容量、唯一实例 ID 和备份。直接复制单机容器不构成高可用部署。

部署配置见[部署指南](./docker/README.md)。业务对象和模块边界见[系统架构设计](./docs/product-planning/02-系统架构设计.md)。

## 安全与数据

### 开始开放访问前

- 替换 Compose 中所有演示密码和 Worker Token，并同步修改所有对应服务。
- 为站点配置 HTTPS、访问日志和访问限制。检查应用、MinIO、管理端及模型配置的网络访问。
- 检查 Compose 端口绑定。Pip Studio 和 MinIO API 当前默认映射到所有宿主机网卡。
- Compose 的 MinIO 初始化服务默认授予匿名对象下载权限。生产环境应根据素材权限要求调整 Bucket 策略。
- 为 `ACCOUNT_CREDENTIAL_ACTIVE_KEY_ID` 和对应 `ACCOUNT_CREDENTIAL_KEY_V1` 配置 AES-256-GCM 加密密钥。数据库中的账号 Secret 依赖原密钥解密。升级与恢复时须保留密钥。
- 分别为 PostgreSQL、MinIO 对象和数据库凭据密钥建立备份与恢复流程。只备份数据库不足以恢复图片和文件。
- 没有公网 HTTPS 回调和密钥配置时，不要启用 WebSub。
- 隔离并限流 Browser Worker、代理及其他会访问外部网络的组件。

### 备份和升级

Compose 将数据库、Redis、MinIO 和日志放入具名 Volume。更新容器镜像不会自动升级数据库 Schema。涉及数据库变更时，先阅读对应发行说明，制作数据库和对象存储的一致备份，再按版本说明迁移。

不要通过 `docker compose down -v` 更新正式环境。该命令会删除 Compose 管理的数据卷。首次初始化中的 Schema SQL也不能重复作为生产升级脚本执行。更多说明见[运维章节](./docker/README.md#运维)。

## 参与开发

### 代码目录

| 路径 | 内容 |
| --- | --- |
| `frontend/` | Vue 3、TypeScript、Vite 创作者前台、工作台与编辑器。 |
| `src/main/java/com/pip/studio/module/` | Java 后端业务模块和 Controller。 |
| `src/main/resources/` | Spring 配置、Mapper、提示词、模板和静态资源目录。 |
| `sql/` | 按模块维护的 PostgreSQL Schema 与种子数据。 |
| `workers/` | 热点 Feed 解析、正文提取与动态网页渲染 Worker。 |
| `docker/` | 完整 Compose、应用 Dockerfile 和依赖调试配置。 |
| `web-admin/` | 使用 pnpm 工作区的 Vben 管理后台。 |
| `docs/product-planning/` | 产品规划、系统架构和前后端研发规范。 |

### 本地验证

后端测试：

```bash
mvn test
```

前端类型检查和生产构建：

```bash
cd frontend
npm ci
npm run build
```

更完整的前端质量检查和静态资源打包命令见[`frontend/package.json`](./frontend/package.json)和[前端开发规范](./docs/product-planning/06-前端开发规范.md)。

开始改动前先读[文档入口](./docs/README.md)。后端任务继续读[后端规范](./docs/product-planning/05-后端开发规范.md)，前端任务继续读[前端规范](./docs/product-planning/06-前端开发规范.md)。

## 开源许可

根目录已包含 Apache License 2.0 文本，但版权声明仍为 `[yyyy] [name of copyright owner]` 占位符。公开发布前请确认该许可证确实适用于 Pip Studio，并将占位符替换为正确的版权声明。`web-admin/LICENSE` 是 Vue Vben Admin 保留的 MIT 许可证，不自动成为 Pip Studio 的项目许可证。第三方代码、平台 Logo、模板和图片还应按各自来源和许可证核对。
