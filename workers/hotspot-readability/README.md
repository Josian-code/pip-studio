# Hotspot Readability Worker

该 Worker 只解析 Spring Boot 已安全抓取的 HTML，不接收外部 URL 抓取任务，也不会主动访问来源网站。
Java 主链路负责 SSRF、重定向、响应大小和 Content-Type 校验，Worker 使用 Mozilla Readability 提取正文，失败后 Java 使用 Jsoup 降级。

## 本地启动

```bash
cd workers/hotspot-readability
npm ci
PIP_READABILITY_AUTH_TOKEN=dev-token npm start
```

## Spring Boot 连接

Docker 部署的端口、内部令牌、并发数和超时直接写在
`docker/readability-worker/docker-compose.yml`，不需要 `.env.example`。Spring Boot 以 JAR
直接运行时使用相同的默认内部令牌：

```text
HOTSPOT_READABILITY_WORKER_ENABLED=true
HOTSPOT_READABILITY_WORKER_BASE_URL=http://127.0.0.1:19093
HOTSPOT_READABILITY_WORKER_AUTH_TOKEN=pip-studio-readability-internal
```

应用和 Worker 都在 Docker 中时，基址使用 `http://pip-studio-readability-worker:8090`。
Worker 未部署或关闭时，原文补齐自动降级到 Java Jsoup 抽取，不影响热点发现和 Feed 采集。
