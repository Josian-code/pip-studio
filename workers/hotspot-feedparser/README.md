# Hotspot Feedparser Worker

该 Worker 只解析 Pip Studio 核心 HTTP Runtime 已经获取的 Feed 字节，不接收来源 URL 抓取指令，
也不会主动访问外部网络。Java 主链路默认使用 ROME，只有主解析失败、按渠道灰度或影子验证时
才调用该服务。

本目录保存 Python 源码、依赖锁和镜像构建文件；部署编排统一放在
`docker/feedparser-worker/docker-compose.yml`。

## 本地源码启动

```bash
cd workers/hotspot-feedparser
python -m pip install --require-hashes -r requirements.lock
uvicorn app:app --host 127.0.0.1 --port 19092
```

## Docker 启动

先确保项目共享网络 `pip-studio-bridge` 已由 PostgreSQL、Redis 或应用 Compose 创建，再执行：

```bash
docker compose -f docker/feedparser-worker/docker-compose.yml up -d --build
```

端口、内部令牌、并发数和等待超时直接写在
`docker/feedparser-worker/docker-compose.yml`，不再依赖 `.env.example`。应用容器与 Worker
使用同一个默认内部令牌；生产环境如需替换，必须同时修改两个 Compose。

Spring Boot 以 JAR 直接运行时设置：

```text
HOTSPOT_FEEDPARSER_WORKER_ENABLED=true
HOTSPOT_FEEDPARSER_WORKER_BASE_URL=http://127.0.0.1:19092
HOTSPOT_FEEDPARSER_WORKER_AUTH_TOKEN=pip-studio-feedparser-internal
```

## Spring Boot JAR 连接

应用也运行在 Docker 中时，改用共享网络内的容器名称：

```text
HOTSPOT_FEEDPARSER_WORKER_BASE_URL=http://pip-studio-feedparser-worker:8090
```

只部署 Spring Boot JAR 且不需要 Feedparser 兼容增强时，保持
`HOTSPOT_FEEDPARSER_WORKER_ENABLED=false`，应用仍使用 ROME 主解析器和 Java 应急解析器。

## 渠道解析策略

渠道级灰度配置放入渠道 `configJson.feedParserPolicy`：

```json
{
  "feedParserPolicy": {
    "primary": "rome",
    "fallback": "feedparser",
    "shadow": "none"
  }
}
```

`shadow` 结果只进入采集记录诊断，不会写入渠道事实或 Observation。

## 发布门禁

依赖或镜像变更后，在 Worker 源码目录执行：

```bash
cd workers/hotspot-feedparser
python -m pip install -r requirements-dev.txt
pip-compile --generate-hashes --output-file=requirements.lock requirements.txt
pip-audit -r requirements.lock
cyclonedx-py requirements requirements.lock --output-reproducible \
  --output-file=../../target/hotspot-feedparser/sbom.cdx.json
docker build --pull -t pip/studio-feedparser-worker:1.0.1 .
./scan-image.sh pip/studio-feedparser-worker:1.0.1
```

`requirements.lock` 是运行镜像唯一允许安装的依赖清单，Docker 构建使用 `--require-hashes`。
运行镜像使用 Alpine 3.22 并在构建时安装可用安全更新，避免把 Debian 通用工具链带入仅负责
Feed 字节解析的最小 Worker。
`scan-image.sh` 是镜像发布门禁：优先使用主机 Trivy，没有主机 Trivy 时使用固定版本
`aquasec/trivy:0.72.0` 容器扫描本机镜像；发现任意 `HIGH` 或 `CRITICAL` 漏洞时返回非零。
主机同时没有 Trivy 和 Docker 时返回 `127`，不得把“扫描器不可用”当成扫描通过。
