<p align="center">
  <img src="./frontend/public/brand-assets/pip-brand-icon.png" alt="Pip Studio" width="96" height="96" />
</p>

<h1 align="center">Pip Studio</h1>

<p align="center"><strong>A creator and publishing workspace for independent creators and small teams</strong></p>

<p align="center">Find ideas in feeds and trends, create articles and images with AI or by hand, manage reusable work and assets, and send approved content to WeChat Official Account drafts.</p>

<p align="center"><a href="./README.md">简体中文</a> · <a href="./docker/README.en.md">Deployment guide</a> · <a href="./docs/README.md">Product and architecture docs (Chinese)</a></p>

![Pip Studio creator workspace](./frontend/public/portal-assets/cta/cta-studio.webp)

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 3.5" />
  <img src="https://img.shields.io/badge/Vue-3-42B883?style=flat-square&logo=vuedotjs&logoColor=white" alt="Vue 3" />
  <img src="https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL 16" />
  <img src="https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white" alt="Docker Compose" />
</p>

> **Project status** Pip Studio is under active development. This README describes workflows present in the current source and included Compose deployment. Planned capabilities and UI placeholders are identified separately. Before publishing, verify licensing, source completeness, and deployment security.

> **Language** The README and deployment guide are available in Chinese and English. The creator workspace UI is currently Simplified Chinese and does not yet include a complete English interface.

## Contents

- [What Pip Studio does](#what-pip-studio-does)
- [Who it is for](#who-it-is-for)
- [What works today](#what-works-today)
- [Feature boundaries](#feature-boundaries)
- [Quick deployment](#quick-deployment)
- [First use](#first-use)
- [Everyday workflows](#everyday-workflows)
- [Architecture](#architecture)
- [Security and data](#security-and-data)
- [Development](#development)
- [License](#license)

## What Pip Studio does

Independent publishing often involves separate trend sites, feed readers, documents, image editors, platform consoles, and task histories. Pip Studio brings those activities into a self-hosted workspace:

```text
Trends, feeds, links, or source material
                  ↓
          Choose a creation path
                  ↓
       AI-assisted or manual editing
                  ↓
        Save work and revisions
                  ↓
      Review and confirm a package
                  ↓
WeChat Official Account drafts / future adapters
```

Pip Studio is more than a prompt box. A workspace can hold account profiles, inspiration sources, creative briefs, work revisions, image assets, task progress, publishing packages, and delivery receipts. Sources and finished work are recorded separately. Generated output remains editable, and asynchronous operations have execution records.

### Three concepts

| Concept | Meaning in Pip Studio |
| --- | --- |
| **Workspace** | The business boundary for a personal studio or team. Registration initializes a default workspace. Work, account settings, assets, and tasks belong to a workspace. |
| **Work** | An editable content asset. Article and image works can be saved, revised, and continued later. |
| **Publish package** | A content snapshot prepared for a target platform account and scenario. It can be reviewed and confirmed before delivery. Each attempt is recorded. |

### How AI fits in

Pip Studio supplies creation workflows, content context, and traceable business records. You choose and configure model providers. Model access, platform authorization, asset storage, and task execution are separate capabilities.

- Manual independent creation and editing can be used without a model API key.
- Generation, rewriting, and some image workflows require a compatible model profile in the workspace. Provider usage and billing are your responsibility.
- Model connectivity depends on the deployment host network, provider region, and credentials.
- A model key does not authorize a publishing account. Configure these credentials separately.

## Who it is for

- Independent creators who want to turn ideas, trends, and past work into reusable content.
- Personal-brand operators managing account profiles, editorial preferences, articles, and delivery preparation.
- Small editorial teams that need their work, assets, and tasks within workspace boundaries.
- Developers who want to inspect, extend, or self-host a creator workflow.

Pip Studio may feel heavyweight if all you need is one-off chat generation. It should not be treated as a finished unattended publishing network, a video-editing pipeline, or a mature business analytics product.

## What works today

This table distinguishes implemented workflows from roadmap direction. Actual platform permissions, external service availability, and model capabilities depend on your deployment and accounts.

| Area | Current source provides |
| --- | --- |
| **Workspaces and accounts** | Registration and login, a default workspace, and workspace-scoped data and actions. |
| **Inspiration and trends** | Browse configured trend channels and subscriptions, then select a source for creation. Multiple collectors and article extractors are available. |
| **Feed subscriptions** | Browse and manage subscriptions, including OPML import. Fetching depends on source websites, proxy settings, and upstream availability. |
| **AI creation flows** | Create article or image briefs from different entry points. Methods include inspiration, reference analysis, material-based creation, and independent creation. |
| **Article workspace** | Edit WeChat article content, manage body revisions, use templates and assets, and save work. |
| **Image workspace** | Prepare image work and WeChat galleries, set canvas and image count, and generate images when a compatible image model is configured. |
| **Assets and templates** | Manage uploaded files, creation assets, templates, and related resources. MinIO stores object data; backend records own its metadata and workspace relationships. |
| **Account settings** | Manage workspace platform accounts, account profiles, creation defaults, and implemented connection credentials. A platform in the catalog does not imply a working publishing adapter. |
| **WeChat draft delivery** | The implemented WeChat adapter can submit articles and newspic image content as WeChat Official Account drafts and store the platform response. |
| **Tasks and audit** | Track asynchronous operations with Commands, Jobs, events, and artifacts. The task view shows execution status. |
| **Administration** | Admin source includes platform, channel, trend-collection, and system-settings pages and APIs. The admin frontend must be built and deployed separately. |

### Four creation methods

| Method | Input | Typical use |
| --- | --- | --- |
| **Inspiration** | A trend, subscription item, or selected topic | Choose a source, add your angle, and continue into a creation workspace. |
| **Reference analysis** | A public article URL | Read accessible page content, analyze its structure, and form a new direction. Availability depends on the source site. |
| **Material-based creation** | User-provided text, images, documents, audio, or video as source material | Assign each source a role such as factual reference, example, or visual reference, then draft or edit. |
| **Independent creation** | A blank workspace. An idea is optional. | Open the editor directly. No model or inspiration source is required for manual writing. |

## Feature boundaries

A planned feature, UI entry, and verified delivery path are different things. Use these boundaries when evaluating the current release:

| Feature | Current status |
| --- | --- |
| Article and image workspaces | Save and edit workflows are available. |
| WeChat Official Account article drafts | Account connection configuration and an adapter that creates drafts are present. |
| WeChat newspic drafts | Image content and a draft-creation adapter are present. |
| Trends and RSS content | Collection and subscription flows exist. Availability depends on upstream services and network access. |
| OpenAI-compatible and other model providers | Multiple provider templates are included. Verify current model IDs, protocols, regions, and account access during setup. |
| Other social platforms | Additional platforms appear in account catalogs and product design. This does not establish real-account publishing tests. |
| Video and audio production workspaces | A complete output pipeline is not yet available. Related entry points may be marked unavailable. |
| Cross-platform analytics and autonomous operations | These remain product direction. Do not assume a complete analytics consumer is available. |
| Public WeChat publishing | The current adapter creates drafts. An account operator reviews and publishes them from WeChat. |

See the [product plan (Chinese)](./docs/product-planning/01-产品总规划.md) and [system architecture (Chinese)](./docs/product-planning/02-系统架构设计.md) for design goals and system boundaries. Planned capabilities in those documents are not automatically part of this release.

## Quick deployment

The complete bilingual instructions are in the [Deployment Guide](./docker/README.en.md) and [部署指南](./docker/README.md). This section shows the first-run path.

### Requirements

- Git
- Docker Engine or Docker Desktop
- Docker Compose v2, available as docker compose
- Network access to container images and npm and Maven dependencies
- Enough CPU, memory, and disk for your usage. Browser Worker runs Chromium. Estimate production resources for feed volume, concurrency, and media storage.

The bundled Compose targets a single host. You do not need Java, Maven, Node.js, PostgreSQL, Redis, or MinIO installed on the host.

### 1. Clone the source

```bash
git clone https://github.com/Josian-code/pip-studio-java.git
cd pip-studio-java
```

For a published build, use the release branch or tag announced by the project. Before a release is available, clone the default branch.

### 2. Configure Compose

Deployment settings live in docker/docker-compose.yml. Compose does not read an .env file. Find placeholders first:

```bash
rg -n "change[_-]me|host.docker.internal|MINIO_PUBLIC_ENDPOINT" docker/docker-compose.yml
```

Set unique strong passwords or tokens for PostgreSQL, Redis, MinIO, and the four workers. Update every consumer consistently. Generate a random value with:

```bash
openssl rand -hex 32
```

| Secret | Services that must match |
| --- | --- |
| PostgreSQL | postgres, database-init, pip-studio |
| Redis | redis, rsshub, pip-studio |
| MinIO | minio, minio-init, pip-studio |
| Feedparser Worker | feedparser-worker and pip-studio |
| Readability Worker | readability-worker and pip-studio |
| Trafilatura Worker | trafilatura-worker and pip-studio |
| Browser Worker | browser-worker and pip-studio |

Review network settings too:

| Setting | What to configure |
| --- | --- |
| MINIO_PUBLIC_ENDPOINT | URL the browser uses to reach object storage. For local development, http://localhost:19000 works. On a server, use a browser-reachable domain or address, ideally behind an HTTPS gateway. |
| HOTSPOT_FETCH_PROXY_HOST / HOTSPOT_FETCH_PROXY_PORT | Outbound proxy used by Spring Boot for external trends and feeds. The template expects a proxy on Docker host port 7890. |
| RSSHub PROXY_URI | Proxy used by RSSHub for upstream sources. |
| RSSBRIDGE_PROXY_URL | Proxy used by RSS-Bridge when fetching pages. |
| PIP_BROWSER_PROXY_SERVER | Proxy used by Chromium in Browser Worker for dynamic pages. |
| Fake-IP settings | Enable only for a trusted proxy that intentionally uses a fake-IP or TUN address range. Disable these settings for direct outbound access. |
| HOTSPOT_WEBSUB_ENABLED | Enable only with a public HTTPS callback domain, signing secret, and correct gateway forwarding. Disabled by default. |

If the host has no proxy, clear the relevant proxy settings and disable the related fake-IP settings. Clearing only the proxy URL while leaving an incompatible fake-IP option can break some fetches.

### 3. Protect server ports

The bundled Compose maps the pip-studio host port 19091 and MinIO API port 19000 to all host interfaces. PostgreSQL, Redis, the MinIO Console, RSSHub, RSS-Bridge, and worker ports bind to loopback.

- For local testing, open http://localhost:19091/pip/.
- On an internet-facing server, do not expose ports 19091 or 19000 without reviewing the access design.
- Put a public deployment behind a gateway with TLS, access controls, request timeouts, and upload limits. Keep database, Redis, worker, and MinIO administration ports in a trusted network.
- The MinIO initializer grants anonymous download access by default. Review and change the object policy for production.

See the [Deployment Guide](./docker/README.en.md) for network and persistence details.

### 4. Validate, build, and start

Run from the repository root:

```bash
docker compose -f docker/docker-compose.yml config --quiet
docker compose -f docker/docker-compose.yml --profile app config --quiet
docker compose -f docker/docker-compose.yml --profile app up -d --build
docker compose -f docker/docker-compose.yml --profile app ps -a
```

The first build pulls base images and downloads npm and Maven dependencies before building the frontend and backend. Duration depends on your network and host.

First-start sequence:

```text
PostgreSQL / Redis / MinIO become healthy
                  ↓
Database schema and seed data, MinIO bucket initialization
                  ↓
RSSHub / RSS-Bridge / four parser workers
                  ↓
Pip Studio application starts
```

Successful initializer containers exit with code 0. That is expected. Inspect initialization and application logs:

```bash
docker compose -f docker/docker-compose.yml logs --tail=200 database-init minio-init
docker compose -f docker/docker-compose.yml --profile app logs --tail=200 pip-studio
```

Health endpoint:

```bash
curl http://localhost:19091/pip/actuator/health
```

Once pip-studio is healthy, open [http://localhost:19091/pip/](http://localhost:19091/pip/).

> **Important** Database initialization is for a new data volume. Schema files such as sql/inspiration/01_schema.sql contain table creation and rebuild logic. Do not manually rerun schema SQL on an existing production database or delete database volumes to update a release.

## First use

### 1. Register and sign in

Open registration in the portal, create an account, then sign in from the login form. Registration initializes a default workspace.

Current frontend validation requires:

- An account name or email-shaped username of 3–64 characters with no spaces.
- A password of 8–32 characters containing uppercase and lowercase letters, a digit, and a special character.

Password recovery, email verification, and enterprise single sign-on depend on the deployed release and should not be assumed.

### 2. Save a work without a model key

After signing in:

1. Open **Ai创作** (AI Creation) in the left navigation.
2. Choose **图文** (Article) or **生图** (Image generation).
3. Choose **独立创作** (Independent creation).
4. Edit manually in the blank workspace.
5. Save the work, then find it under **作品** (Works) to continue editing.

This checks login, workspace, database, and static assets without a model API key or WeChat account.

### 3. Configure a model

Model profiles are scoped to a workspace:

1. Open **模型配置** (Model settings) from the user menu.
2. Select a provider for a text or image model.
3. Enter the provider's API endpoint, model identifier, and key.
4. Save and run a small creation task to verify network access, credentials, quota, and protocol compatibility.

Provider templates and a custom OpenAI-compatible option are included. Preset model IDs are defaults, not promises of current availability. Check the provider console for its Base URL, model list, key permissions, supported region, and pricing. The seeded api.example.invalid model is a placeholder and cannot call a real service.

### 4. Create from an inspiration source

1. Open **灵感** (Inspiration) in the left navigation.
2. Choose an available trend, subscription item, or source.
3. Open creation and choose an output format.
4. Review the adopted source and brief, then add your own angle.
5. Generate or edit in the creation workspace.
6. Review and save the final work.

Some sources require RSSHub, RSS-Bridge, a proxy, or a parser worker. A healthy container does not guarantee every upstream website remains reachable. Follow source-site terms and respect copyright and personal information.

### 5. Connect WeChat and create a draft

Skip this section if you do not have a WeChat Official Account.

1. Open **社交媒体** (Social Media), add a platform account in the workspace, and select WeChat Official Account.
2. The account administrator obtains the AppID and AppSecret from the WeChat Official Account console and enters the required identity and connection credentials.
3. Save and check the connection using the account settings flow.
4. In Ai创作, select the WeChat account and the article or newspic scenario. Prepare the content and media.
5. Open publishing preparation and verify the account, title, summary, cover, body, or images.
6. Review the final preview and confirm sending to the WeChat draft box.
7. Inspect the draft in the WeChat console. The account operator publishes it from WeChat.

Do not put an AppSecret in an article, prompt, ordinary source file, or screenshot. Configure credential-encryption keys before saving account credentials. See [Credential encryption](./docker/README.en.md#local-credential-encryption-key).

## Everyday workflows

### Start from a blank idea

With **独立创作** (Independent creation), begin with a manual draft and use configured models for generation, continuation, rewriting, or asset preparation as needed. The idea field is optional, and a blank work does not require an inspiration source. Saved work remains editable.

### Analyze a public URL

Choose **爆款复刻** (Remix a popular post) and enter a public page URL. Reading depends on the page's availability, markup, anti-bot policy, and deployed proxy. Treat results as writing inspiration. Do not copy copyrighted work verbatim or present an AI summary as a verified source.

### Create from your own material

Choose **内容创作** (Create from materials), upload source material, and assign its purpose in the form. The current interface accepts text, image, Office document, PDF, audio, and video source formats. Limits also depend on the upload workflow and server configuration. Uploaded files belong to the active workspace. Check permissions, personal information, and retention requirements before upload.

### Find work and settings

- **作品** (Works) contains articles and image works for review and continued editing.
- **素材** (Materials) contains uploaded and generated media, templates, and reusable assets.
- **运营 / 任务** (Operations / Tasks) shows the status and history of asynchronous creation, image, and publishing work.
- **社交媒体** (Social Media) manages account profiles, preferences, and platform connections.
- **模型配置** (Model settings) in the user menu configures text and image providers for the active workspace.

Navigation also includes GEO and AI tools. A catalog entry or link to an external service does not mean Pip Studio hosts or verifies that service.

## Architecture

Pip Studio keeps product rules and data ownership in a modular monolith. Collection and parsing capabilities run as separate workers. In the single-host Compose deployment, the creator frontend is built into the Spring Boot JAR. The same web service serves static assets and APIs under the configured context path.

```mermaid
flowchart TB
  Creator["Creator browser"] --> Gateway["Optional HTTPS gateway / reverse proxy"]
  Gateway --> Web["Pip Studio Spring Boot Web"]
  Web --> U["user / workspace / account"]
  Web --> I["inspiration / content / material"]
  Web --> E["execution / publish / operation"]
  Web --> AI["ai / tool / agent"]
  U --> PG[("PostgreSQL")]
  I --> PG
  E --> PG
  AI --> PG
  Web --> Redis[("Redis · sessions, cache, locks, queue")]
  Web --> MinIO[("MinIO · images, files, job artifacts")]
  Web --> Sources["RSSHub / RSS-Bridge"]
  Web --> Workers["Feedparser / Readability / Trafilatura / Browser"]
  Web --> Models["Workspace-configured model APIs"]
  Web --> WeChat["WeChat draft API"]
```

### What happens to a creation request

1. The user creates a brief from an inspiration item, material, URL, or blank editor. The source, account profile, and objective enter workspace context.
2. Operations that need background work enter a Command and Job flow and run through backend task services.
3. JobEvent records state changes and progress. JobArtifact indexes files and execution outputs. The backend owns task state; the browser displays and operates on it.
4. Generated or edited output is saved as work and a content revision. Reusable images, files, and templates belong to the material module.
5. Publishing preparation creates a versioned PublishPackage for a target account and scenario. Checks run before the user confirms delivery.
6. PublishAdapter executes only implemented platform capabilities. Each external action creates a PublishAttempt and stores the response. Creating a draft does not publish it publicly.

### Module responsibilities

| Module | Data and responsibility |
| --- | --- |
| user / workspace | Identity, membership, default workspace, asset ownership, and permission boundaries. |
| account | Platform catalog, workspace accounts, profiles, content defaults, and encrypted credentials. |
| inspiration | Trends, sources, channels, subscriptions, and adopted inspiration. |
| content | Briefs, article and image works, body, editing state, and revisions. |
| material | Uploaded files, images, templates, object metadata, and asset references. |
| execution | Commands, confirmations, Jobs, events, artifacts, retries, and background execution. |
| publish | Plans, versioned publishing packages, adapters, attempts, and receipts. |
| ai / agent / tool | Workspace model settings, orchestration, tool definitions, and execution boundaries. |
| operation / billing / audit | Operations records, usage and quota, and security audit. |
| external | Model, platform, trend-source, and other external-service clients. |

### Data storage

| Data | Primary store | Responsibility |
| --- | --- | --- |
| Users, workspaces, accounts, work, revisions, tasks, and publishing attempts | PostgreSQL | Durable business facts and ownership relationships. |
| Login sessions, trend caches, and coordination state | Redis | Cache, locks, concurrency control, and job infrastructure. |
| Images, uploads, covers, and job artifacts | MinIO | Binary objects referenced by backend metadata. |
| Frontend assets | Spring Boot JAR static directory | Serves the frontend and API through the same web entry point. |

Redis is not the sole source of truth for business data. A MinIO key does not replace the database's asset and permission record. A local filesystem path is not a workspace asset record.

### Deployment models

- **Default:** Docker Compose runs PostgreSQL, Redis, MinIO, collection dependencies, and Pip Studio on one host.
- **Local development:** Compose runs dependencies. IDEA starts Spring Boot with the dev profile, and Vite serves the frontend with hot reload.
- **Admin console:** web-admin has a separate pnpm workspace. The default application image does not build or include its static assets.
- **Multiple instances:** Redis, database leases, and instance identifiers support shared-resource designs, but the included Compose is single-host. Multi-instance deployments need separately designed database, Redis, object storage, gateway, worker capacity, unique instance IDs, and backups. Copying single-host containers is not a high-availability deployment.

See the [Deployment Guide](./docker/README.en.md) for configuration and operations. See the [system architecture document (Chinese)](./docs/product-planning/02-系统架构设计.md) for detailed business boundaries.

## Security and data

### Before exposing a deployment

- Replace all example passwords and worker tokens and update every service that uses each value.
- Configure HTTPS, access logs, and access controls for the site, MinIO, the admin console, and model settings.
- Review port bindings. Pip Studio and the MinIO API currently bind to all host interfaces by default.
- The Compose MinIO initializer grants anonymous object downloads. Review the bucket policy against the sensitivity of stored media.
- Configure ACCOUNT_CREDENTIAL_ACTIVE_KEY_ID and ACCOUNT_CREDENTIAL_KEY_V1 with an AES-256-GCM key. Saved account secrets require the original key to decrypt. Preserve it through upgrades and recovery.
- Back up PostgreSQL, MinIO objects, and credential-encryption keys separately. A database backup alone does not restore images or files.
- Do not enable WebSub without public HTTPS callback and signing-key configuration.
- Isolate and rate-limit Browser Worker, proxy, and other components that access external networks.

### Backups and upgrades

Compose stores PostgreSQL, Redis, MinIO, and logs in named volumes. Updating a container image does not automatically migrate the database schema. For schema changes, read release notes, create consistent database and object-storage backups, and apply the release migration.

Do not use docker compose down -v to update a production deployment. It removes data volumes managed by the Compose project. Initialization schemas are not production migration scripts. See [Operations](./docker/README.en.md#operations).

## Development

### Repository layout

| Path | Contents |
| --- | --- |
| frontend/ | Vue 3, TypeScript, and Vite creator portal, workspace, and editors. |
| src/main/java/com/pip/studio/module/ | Java backend business modules and controllers. |
| src/main/resources/ | Spring configuration, mappers, prompts, templates, and static assets. |
| sql/ | PostgreSQL schemas and seed data organized by module. |
| workers/ | Feed parsing, article extraction, and dynamic page-rendering workers. |
| docker/ | Full Compose file, app Dockerfile, and dependency debugging configs. |
| web-admin/ | Vben admin console in a pnpm workspace. |
| docs/product-planning/ | Product plan, system architecture, and engineering standards. |

### Local checks

Backend tests:

```bash
mvn test
```

Frontend type check and production build:

```bash
cd frontend
npm ci
npm run build
```

For full frontend checks and static packaging commands, see frontend/package.json and the [frontend engineering rules (Chinese)](./docs/product-planning/06-前端开发规范.md).

Read the [documentation index (Chinese)](./docs/README.md) before contributing. Backend changes should also follow the [backend rules (Chinese)](./docs/product-planning/05-后端开发规范.md).

## License

The repository root contains the text of the Apache License 2.0, but its copyright notice still has the `[yyyy] [name of copyright owner]` placeholder. Before publishing, confirm that this license is intended to apply to Pip Studio and replace the placeholder with the correct copyright notice. `web-admin/LICENSE` is the MIT license retained for Vue Vben Admin. It does not license Pip Studio as a whole. Review third-party code, platform logos, templates, and images separately.
