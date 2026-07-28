# Hotspot Browser Worker

该 Worker 仅在 Readability 与 Trafilatura 都未达到正文质量阈值时渲染动态网页。它独立限制并发、请求数量、DOM 大小，并在每个浏览器子请求前校验 DNS 和内网地址。

```bash
docker compose -f docker/browser-worker/docker-compose.yml up -d --build
```

端口、内部令牌、并发、渲染预算和超时直接写在
`docker/browser-worker/docker-compose.yml`，不需要 `.env.example`。Spring Boot 使用
`HOTSPOT_BROWSER_WORKER_*` 配置连接；生产环境必须把 Worker 放在受限网络中并保持两端令牌一致。
