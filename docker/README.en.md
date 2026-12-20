# Pip Studio Deployment Guide

[简体中文](./README.md)

This guide covers first-time deployment, updates, operations, and local development. Use `docker/docker-compose.yml` for a complete deployment. The other Compose files under `docker/` are intended for isolated dependency debugging.

All Compose files share the project name `app` and network `app-bridge`. Avoid `--remove-orphans` when starting individual services so the other containers in the group stay available.

New installations use database, user and bucket `app`. Before upgrading, pass existing settings via `--env-file` and preserve any bind mounts. Reuse the database and initialization marker volumes together. Supported overrides include `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `REDIS_PASSWORD`, `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `MINIO_BUCKET`, `POSTGRES_DATA_VOLUME`, `DATABASE_INIT_STATE_VOLUME`, `REDIS_DATA_VOLUME`, `MINIO_DATA_VOLUME`, `APP_LOGS_VOLUME`.

## Topology

```text
Browser
  -> app (Spring Boot: frontend static assets + API)
      -> PostgreSQL / Redis / MinIO
      -> RSSHub
      -> Model providers and WeChat Official Account API
```

The five long-running services are Pip Studio, RSSHub, PostgreSQL, Redis and MinIO. The database and bucket initialization containers exit after setup. Pip Studio reads RSSHub feeds directly. X uses its existing FxTwitter integration.

`app` is a modular monolith. During the Docker multi-stage build, the Vue creator app is copied into `src/main/resources/static`. Spring Boot serves the app and API under `/pip/`. PostgreSQL stores business facts, Redis stores sessions, caches, locks, and queue state, and MinIO stores images, attachments, publishing-package files, and execution artifacts.

## Requirements

- Docker Engine or Docker Desktop
- Docker Compose v2
- Git
- Network access to container registries, npm, and Maven Central

The host does not need JDK, Maven, Node.js, PostgreSQL, Redis, or MinIO. The Compose stack and image builds provide them.

The first build downloads frontend and backend dependencies. Allow space for build caches and media.

## First-run configuration

### 1. Get the source

```bash
git clone https://github.com/Josian-code/pip-studio-java.git
cd pip-studio-java
```

### 2. Review the Compose template

The complete deployment configuration is in [`docker-compose.yml`](./docker-compose.yml). It does not use an `.env` file. Find placeholders first:

```bash
rg -n "change[_-]me|MINIO_PUBLIC_ENDPOINT" docker/docker-compose.yml
```

Replace every sample credential containing `change_me` or `change-me` and keep the same secret aligned between the initializer and application services:

| Secret | Services that must match |
| --- | --- |
| PostgreSQL password | `postgres`, `database-init`, `app` |
| Redis password | `redis`, `rsshub`, `app` |
| MinIO password | `minio`, `minio-init`, `app` |

Review these environment-specific values as well:

- `MINIO_PUBLIC_ENDPOINT` must be reachable by the browser. It is not the Docker network address.
- RSSHub uses a direct connection by default. Set `RSSHUB_PROXY_URI` only if your network needs a proxy reachable from the container.
- For application requests such as X, set `HOTSPOT_FETCH_PROXY_HOST` and `HOTSPOT_FETCH_PROXY_PORT` if needed. Enable `HOTSPOT_FETCH_ALLOW_FAKE_IP_NETWORK` only with a trusted fake-IP proxy.
- Keep `HOTSPOT_WEBSUB_ENABLED=false` unless you have a public HTTPS callback endpoint.
- For multiple application instances, set a unique `APP_ID_WORKER_ID` per instance and inject stable `PIP_STUDIO_PUBLISH_INSTANCE_ID` and `PIP_STUDIO_PUBLISH_ADAPTER_DEPLOY_VERSION` values.

Use an external secret manager or controlled deployment secrets in production. Never commit model keys, platform credentials, cookies, MinIO secrets,.

### First deployment checklist

Before making the application available to other users:

1. Replace all sample database, and middleware credentials and update every consumer consistently.
2. Review host port bindings. The application on port 19091 and MinIO API on 19000 listen on all host interfaces by default. PostgreSQL, Redis, and RSSHub debug ports bind to loopback.
3. Put HTTPS, a domain, access logs, request timeouts, and upload limits in a gateway in front of the application. Use an HTTPS object-storage address reachable by the browser.
4. Review the bucket policy in the MinIO initializer. The anonymous download setting is for local demonstration, not a private media access policy.
5. Configure a stable AES-256-GCM key for account credentials, record its key ID, and store the key in a secret manager or a restricted configuration file.
6. Back up PostgreSQL, MinIO objects, and credential-encryption keys separately. Test restoration before adding real accounts and assets.
7. Test registration, manual editing, file upload, and previews as a normal user. Use a dedicated test account to verify model billing, provider permissions, and publishing actions.

This Compose file is a single-host evaluation template. It does not configure a public domain, TLS, public deployment access controls, offsite backups, disaster recovery, or high availability.

### 3. Validate the Compose file

```bash
docker compose -f docker/docker-compose.yml config --quiet
docker compose -f docker/docker-compose.yml --profile app config --quiet
```

## Complete Docker deployment

### Build and start

```bash
docker compose -f docker/docker-compose.yml --profile app build
docker compose -f docker/docker-compose.yml --profile app up -d
docker compose -f docker/docker-compose.yml --profile app ps -a
```

The build does the following:

1. Builds the `frontend/` creator app with Node.js.
2. Compiles Spring Boot with Maven and Java 21, embedding the creator assets in the JAR.
3. Pulls the RSSHub image.

On the first start, the stack waits for PostgreSQL, Redis, and MinIO to become healthy, then initializes the database and bucket. The database initializer applies `sql/*/01_schema.sql` and seed data in module order. It writes a completion marker to the `database_init_state` volume, so later restarts do not rebuild the database.

Inspect initialization:

```bash
docker compose -f docker/docker-compose.yml logs -f database-init minio-init
```

### Endpoints

| Service | Address | Purpose |
| --- | --- | --- |
| Creator app and API | `http://localhost:19091/pip/` | Product entry point |
| Actuator health | `http://localhost:19091/pip/actuator/health` | Liveness and readiness |
| PostgreSQL | `127.0.0.1:15432` | Local debugging |
| Redis | `127.0.0.1:16379` | Local debugging |
| MinIO API | `http://localhost:19000` | Object access |
| MinIO Console | `http://localhost:19001` | Object administration |
| RSSHub | `http://127.0.0.1:1200` | Local debugging |

PostgreSQL, Redis, and RSSHub are bound to localhost by default. The MinIO API currently binds to all host interfaces for browser previews. In production, put it behind a gateway and apply HTTPS and least-privilege object policies.

### Building the admin console

The default application image contains the creator app only. The admin console lives in `web-admin/apps/web-antd` and uses a separate pnpm workspace:

```bash
cd web-admin
corepack enable
pnpm install --frozen-lockfile
pnpm run build:antd
cd ..
```

The output is `web-admin/apps/web-antd/dist`. To copy it into the Spring Boot static tree:

```bash
cd frontend
npm ci
npm run sync:admin
npm run verify:static
```

The configured production admin path is `/pip/admin/`. The default [`docker/app/Dockerfile`](./app/Dockerfile) clears its static directory during the image build before copying in the creator app. Therefore the static sync is not included in the default Docker image.

There are two deployment options. Host `web-admin/apps/web-antd/dist` separately through Nginx or a same-origin gateway and route API requests through the same domain. Or build both frontends on the host, sync their static assets, and package Spring Boot directly with Maven:

```bash
cd frontend
npm ci
npm run build:backend
cd ..
mvn -DskipTests package
```

`build:backend` builds the creator app and Vben admin app, syncs static resources, and validates the output. The resulting Maven JAR can contain both frontends. The default Compose Dockerfile still builds only the creator app.

## Local development

### Run the backend from IDEA

Start dependencies without the `app` application container:

```bash
docker compose -f docker/docker-compose.yml up -d
```

Local development requires JDK 21, Maven, and Node.js 22. The admin console uses pnpm 10.33.4 and requires Node.js 22.18 or 24. The complete Docker deployment does not require these tools on the host.

Run `PipStudioApplication` with the `dev` profile in IDEA. The backend listens on `http://localhost:9999/pip/`, and Vite proxies API requests there by default.

Run the creator frontend:

```bash
cd frontend
cp .env.example .env.local
npm ci
npm run dev
```

Keep `VITE_BASE_PATH` and `VITE_PUBLIC_PATH` at `/pip/` in `.env.local`. Change `VITE_DEV_BACKEND_TARGET` or `VITE_DEV_OBJECT_STORAGE_TARGET` only when the local ports differ.

### Local credential encryption key

Account connection credentials are stored with AES-256-GCM. Development reads the key from `.local/credential-encryption.properties` or environment variables. The file is ignored by Git:

```bash
mkdir -p .local
```

Create `.local/credential-encryption.properties` with:

```properties
pip-studio.credential-encryption.active-key-id=v1
pip-studio.credential-encryption.keys.v1=<base64-encoded-32-byte-key>
```

Generate a key with:

```bash
openssl rand -base64 32
```

Existing credentials need their original key. Do not remove an active key or generate a replacement just to redeploy. Production instances must receive the same key ring.

### Model configuration

Model profiles belong to a workspace. The SQL seed only contains `api.example.invalid` and placeholder models. Before using AI creation, configure a provider, base URL, model name, and key in the workspace model settings.

## Operations

### Back up and restore

Recovery needs the PostgreSQL records, MinIO objects, and account credential-encryption keys. A SQL dump cannot restore image files. Without the encryption key, saved platform credentials cannot be read. Store backups somewhere isolated from the application host with restricted access.

Pause services that write data, then create a PostgreSQL custom-format dump:

```bash
mkdir -p backups
docker exec postgres pg_dump -U app -d app -Fc > backups/app.dump
```

Use MinIO Client to mirror the bucket to an encrypted, access-controlled backup directory:

```bash
mc alias set local http://localhost:19000 app_minio '<MINIO_PASSWORD>'
mc mirror --preserve local/app ./backups/app-objects
```

MinIO Client stores access keys in its local client configuration. Use a restricted deployment account and backup directory. Do not expose production secrets in shared terminals.

To restore into an empty database and bucket, restore the objects first, then the SQL data:

```bash
mc mirror --preserve ./backups/app-objects local/app
cat backups/app.dump | docker exec -i postgres pg_restore -U app -d app --no-owner --clean --if-exists
```

These commands use the current single-host Compose container names and default database name. Test production recovery in isolation first, including PostgreSQL versions, extensions, bucket policies, object URLs, and the credential-encryption key. Stop the application before restoring so they cannot write during recovery.

View logs:

```bash
docker compose -f docker/docker-compose.yml --profile app logs -f app
docker compose -f docker/docker-compose.yml logs -f database-init minio-init
docker compose -f docker/docker-compose.yml logs -f rsshub
```

Update and rebuild:

```bash
git pull
docker compose -f docker/docker-compose.yml --profile app build
docker compose -f docker/docker-compose.yml --profile app up -d
```

Do not remove the PostgreSQL, Redis, MinIO, or initialization-state volumes to update an image. For schema changes, read the release notes and take a backup before applying a migration.

Stop services while keeping data:

```bash
docker compose -f docker/docker-compose.yml --profile app down
```

Delete Compose containers and data for a development rebuild only. Do not use this as a routine update command:

```bash
docker compose -f docker/docker-compose.yml --profile app down -v
```

## Verification

Backend tests:

```bash
mvn test
```

Minimum frontend check:

```bash
cd frontend
npm run build
```

Full frontend and static checks:

```bash
cd frontend
npm run lint -- --max-warnings 0
npm run stylelint -- --max-warnings 0
npm run test
npm run build:backend
```

## Troubleshooting

### `app` never starts

Inspect dependencies and initialization logs:

```bash
docker compose -f docker/docker-compose.yml --profile app ps -a
docker compose -f docker/docker-compose.yml logs --tail=200 database-init minio-init app
```

Common causes are mismatched passwords, a placeholder `MINIO_PUBLIC_ENDPOINT`, or an RSSHub image that cannot be pulled.

### The page loads but image previews fail

Check that `MINIO_PUBLIC_ENDPOINT` is reachable from the browser and that the MinIO API port is allowed by the firewall. The backend uses `MINIO_ENDPOINT`, while browser previews use `MINIO_PUBLIC_ENDPOINT`. They can be different addresses.

### Feeds or hot topics fail to fetch

Check RSSHub health and the specific route. If you enabled a proxy, check connectivity from the container.

### Local credentials cannot be decrypted after login

Confirm that `.local/credential-encryption.properties` still contains the configured `active-key-id` and key, and that the Base64 value decodes to exactly 32 bytes. Changing the key does not recover credentials encrypted with the previous key.

## Security boundaries

- Inject production passwords, model keys, platform authorization through deployment secrets.
- Expose only the gateway-protected Pip Studio and required object-storage endpoints to the public network.
- RSSHub, proxy, and WebSub access external networks. Enable them with network isolation, authentication, rate limits, and audit logging.
- The current WeChat adapter creates drafts. It does not bypass platform review or publish publicly on behalf of the operator.
- The root contains Apache License 2.0 text, but its copyright notice is still a template placeholder. Confirm the license scope and fill in the correct copyright notice before publishing.
