# Hotspot Trafilatura Worker

该 Worker 只解析 Spring Boot 已安全抓取的 HTML，不主动访问来源网站。只有 Readability 质量不足时才调用。

```bash
docker compose -f docker/trafilatura-worker/docker-compose.yml up -d --build
```

端口、内部令牌、并发数和请求上限直接写在
`docker/trafilatura-worker/docker-compose.yml`，不需要 `.env.example`。Spring Boot 使用
`HOTSPOT_TRAFILATURA_WORKER_*` 配置连接；未部署或关闭时会继续降级，不影响热点采集。
