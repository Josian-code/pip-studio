# 无参数订阅渠道真实抓取审计（2026-07-24 至 2026-07-26）

## 结论

原先统一标记为 `NETWORK_RESTRICTED` 的 1,810 条渠道已逐条进入隔离复验，能够恢复的渠道已经恢复；仍失败的渠道按真实原因重新分类。所有失败记录继续保留在统一渠道表中，但不会出现在用户可直接订阅的目录里。

本次基线来自 canonical catalog 和本机 PostgreSQL 真实渠道配置，验证直接复用生产 `HotspotSourceFetchService`、HTTP 客户端、Feed 解析器和 RSS 热榜 Adapter，不启动 Spring Boot。

| Provider | 无参数渠道 | 当前可订阅 | 保留但不可直接订阅 | 通过率 |
| --- | ---: | ---: | ---: | ---: |
| 直连 Feed（含从 RSSHub 安全替换到原生 Feed） | 4,734 | 4,715 | 19 | 99.60% |
| RSSHub | 2,229 | 1,869 | 360 | 83.85% |
| 合计 | 6,963 | 6,584 | 379 | 94.56% |

“当前可订阅”只统计审计范围内不需要用户参数、服务端必需凭据或渠道实例化参数的固定可执行渠道，并且必须满足 `active + followable=true`。与治理前的 5,063 条相比，本轮净恢复 1,521 条。

## 最终状态

| 目录状态 | 数量 | 产品行为 |
| --- | ---: | --- |
| `active + followable=true` | 6,584 | 用户可直接订阅，订阅后立即触发首次采集 |
| `paused` | 363 | 保留记录，暂不允许直接订阅，等待上游或 Provider 修复后复验 |
| `restricted` | 10 | 保留记录，当前网络、反爬或访问策略受限 |
| `disabled` | 6 | 保留审计记录，参考地址已确认失效 |

不可直接订阅的 379 条具体原因：

| 原因 | 数量 |
| --- | ---: |
| 上游 HTTP 503 | 298 |
| RSSHub 路由在独立实例长预算内仍超时 | 28 |
| 上游返回空内容或无可用条目 | 20 |
| 已由规范原生 Feed 替代的重复 RSSHub 渠道 | 14 |
| 直连或上游网络不可达 | 5 |
| 上游 HTTP 403 | 4 |
| 页面未发现可用 Feed | 3 |
| 上游 HTTP 404 | 3 |
| 上游 HTTP 429 | 1 |
| 上游 HTTP 502 | 1 |
| 上游 HTTP 521 | 1 |
| 无效路由已由规范实例替代 | 1 |
| 合计 | 379 |

## 本轮修复

- 1,796 条 RSSHub 目标在独立 `pip-studio-rsshub-audit` 容器中分批验证，避免单个慢路由拖垮整批结果；对最终失败项又进行了分钟级隔离复验。
- 首轮恢复 600 条 RSSHub 渠道；对瞬时 503 和无状态失败进行第三轮独立复验，再恢复 19 条。
- 直连渠道恢复 5 条，并修正 `moerats`、`jeffjade` 两个迁移后的 Feed 地址；本轮末次复验又将 `wklken` 从 2.9 MiB 的旧历史 Feed 迁移到当前 7 KiB 规范 Feed，并恢复 `The Daily Star`，最终仍有 19 条直连渠道保留为不可直接订阅。
- `weibo-news` 的 RSSHub 路由能稳定返回 5 条完整内容，原配置错误要求至少 10 条。阈值改为 5 后，生产 Adapter 实测 HTTP 200，标题、URL、封面、排名和外部 ID 均为 5/5，渠道已恢复为 `active + followable=true`。
- 对 23 条空内容渠道再次复验，`The Daily Star`、全民 K 歌和 Twitch 3 条连续两次解析成功并恢复；其余 20 条继续保持 `paused`，没有误标为可用。
- 4 条大体积 Feed 通过单渠道 `maxResponseBytes` 受控预算恢复，默认 5 MiB 限制保持不变，单渠道硬上限为 32 MiB。
- 对 1,211 条 RSSHub 失败路由执行官网原生 Feed 发现，真实解析恢复 118 条；其中 45 条语义和频道身份完全一致，已安全替换，14 条重复 RSSHub 渠道标记为由规范源替代。站点级 Feed、错误作者、错误标签等语义不一致结果没有冒充修复。
- 对最终直连失败再次使用生产抓取链路复验，`ENS`、`Time.news`、`Hans362's Blog`、`Knack`、`白板报`、`wklken` 和 `The Daily Star` 已恢复；按当前覆盖清单仍有 19 条直连渠道继续保留真实失败状态。
- 对 349 条 `UPSTREAM_UNAVAILABLE` RSSHub 渠道执行当前时点复验，筛出 12 条成功候选；逐条低并发二次验证全部通过后才恢复，没有使用高并发产生的新失败覆盖旧证据。
- 剩余慢路由已经在独立实例、60/75 秒长预算和原生 Feed 发现流程中复核，不再笼统标成“网络受限”，当前明确标记为 `rsshub_route_timeout` 的为 28 条。
- 2026-07-26 再次复验 337 条 RSSHub `UPSTREAM_UNAVAILABLE` 渠道和 2 条直连上游错误；快速轮得到 4 条成功候选，单并发长预算二次确认后恢复过早客、Apple 和 Apple 安全更新 3 条。Bilibili 候选第二次返回 HTTP 503，未误恢复；2 条直连来源仍分别返回 HTTP 502 和 521。
- 对快速轮中 39 条超时目标继续执行 60/75 秒长预算复验，得到 7 条成功候选；单并发二次确认全部通过，恢复 Kiro 更新日志、MeriTalk 文章、西南交大体育、淘宝 MySQL 月报、再漫画更新、InspireHEP 作者和 Everia 搜索。20 条空内容、5 条反爬/限流和 5 条网络/TLS 边界同日复验均未新增通过。
- 对最后 5 条直连网络失败再次使用单并发生产链路复验：Fleek 为连接读取超时，`retompi` 为 TLS 握手被上游终止，`spreitzenbarth` 为证书域名不匹配，`maie.name` 迁移后的 `mecll.com` 只下发叶子证书而缺少可信中间证书链，颜海镜为默认 15 秒总请求预算超时。5 条均未发现同频道、可信 HTTPS 且能通过生产解析的替代源。
- 颜海镜官网声明的 `/atom.xml` 也已单独验证；该 Feed 约 2.8 MiB，在默认 15 秒预算内仍超时。没有为了单个慢 Feed 提高全部公开来源的全局超时，也没有关闭 TLS 校验或替换为语义不同的站点 Feed。

## 验证口径

- 直连 Feed 使用生产采集链路和受控响应预算。
- RSSHub 先使用 18 秒隔离批次，再对超时目标使用 60/75 秒长预算复验。
- 对瞬时 503、无状态失败和长超时目标分批复验；末次 349 条复验新增恢复 12 条。
- 对 23 条空内容目标单独复验；新增恢复 3 条，剩余 20 条仍无有效内容。
- `PASS` / `PASS_WITH_FALLBACK` 必须由生产解析链路得到至少一条有效内容。
- 本节 6,963 条基线统计未计入 RSS-Bridge；RSS-Bridge 后续扩展结果见下文独立章节。
- 需要用户参数或服务端必需凭据的模板不计入本次基线。
- 单轮测试都控制在分钟级，没有执行 24 小时稳定性测试。
- TLS 失败必须修复上游证书链或迁移到可信同语义来源，禁止通过跳过证书校验恢复；公开 Feed 请求预算保持全局有界，极少数超慢来源不能占用普通采集连接池。

## 权威产物

- `direct-summary.json`、`direct-failures.csv`：首轮直连 Feed 审计基线。
- `rsshub-summary.json`、`rsshub-failures.csv`：首轮 RSSHub 审计基线。
- [`channel-availability-overrides.json`](./channel-availability-overrides.json) 保存当时的可用性、来源修复和失败状态，现库快照已取代该批覆盖数据。
- `canonical-channel-catalog.json`：统一平台和渠道目录；目录生成器将可用性覆盖投影到渠道 SQL。
- `sql/inspiration/04_channel_hotlist.sql`、`05_channel_subscription.sql`、`06_channel_template.sql`：数据库最终渠道投影。

## 数据库结果

2026-07-25 已按 `01_schema -> 02_platform -> 03_platform_logo -> 04_channel_hotlist -> 05_channel_subscription -> 06_channel_template -> 07_init_data` 完成一次全量初始化；2026-07-26 最新恢复状态写回后已再次真实刷新订阅渠道分片。实库结果：

- 平台：5,509 条。
- 渠道：9,506 条。
- 热榜渠道分片：155 条。
- 订阅渠道分片：6,988 条。
- 参数化模板分片：2,363 条。
- 数据库中具备订阅能力的可执行渠道共 7,061 条，其中 73 条同时具备热榜能力；排除 65 条服务端配置前置项和 33 条尚未部署 RSS-Bridge 的固定频道后，本次无参数审计范围为 6,963 条。
- 无参数审计范围实库状态：`active + followable=true` 6,584 条，保留但不可直接订阅 379 条。
- `weibo-news`：`active | followable=true | on_follow | minimumSnapshotItemCount=5 | PASS`。
- 最终复验恢复的 5 条直连渠道均为 `active | followable=true | PASS`。

## RSS-Bridge 扩展结果（2026-07-26）

RSS-Bridge 已作为独立容器接入，目录完整覆盖当前参考版本的 501 个 Bridge、669 个 context，最终形成 573 条渠道记录。本轮只新增和更新 RSS-Bridge 投影，没有改写上述 6,963 条无参数订阅渠道；`channel-availability-overrides.json` 的 SHA-256 仍为 `0b6e8751f5a5f12dd8d72d71bc50f5e45844308dc247db3be890a8c2c98ea476`。

| 类型 | 数量 | 目录行为 |
| --- | ---: | --- |
| 无参数且真实抓取通过 | 170 | 展示；用户不需要填写来源参数即可创建订阅 |
| 需要用户参数的模板 | 285 | 其中 269 条展示，提交参数后先验证再创建订阅 |
| 无参数但当前抓取失败 | 81 | 保留记录并隐藏，不允许直接订阅 |
| RSS-Bridge 渠道记录合计 | 573 | 平台和渠道统一目录中的完整记录 |

81 条无参数失败来源已经按真实结果分类：`REQUIRES_AUTH` 23 条、`UPSTREAM_EMPTY` 25 条、`UPSTREAM_UNAVAILABLE` 20 条、`REFERENCE_OBSOLETE` 9 条、`NETWORK_RESTRICTED` 4 条。失败来源没有删除，也没有用语义不同的 Feed 冒充修复；只有重新抓取到至少 1 条有效 RSS/Atom 内容后才允许恢复展示。

当前开发库已定向刷新 573 条 RSS-Bridge 渠道，目录与数据库的配置哈希、生命周期和可见状态全部一致；开发库总量为 5,825 个平台、10,081 条渠道。参数模板轻量实网抽样结果：Futura High-Tech 20 条、Bukowskis 英文源 100 条、Yorushika `suis` 分类 2 条。

## RSSHub 源码覆盖复核（2026-07-26）

以 `/Users/burningice/Desktop/热点/RSSHub` 的 `00eb86272ed8b722a702632f4f86998316b8808d` 源码为参考，按 `namespace + route source location` 识别逻辑路由，避免把同一处理器声明的兼容别名重复计算为多个渠道。审计结果写入 `rsshub-source-coverage.snapshot.json`。

- 参考源码包含 3,240 个逻辑路由定义，其中 3,238 个可通过 TypeScript AST 直接解析；北航图书馆新书和鸣潮新闻 2 个动态路径定义通过快照中的源码位置完成覆盖确认。
- 参考源码路由在 `rsshub-routes.snapshot.json` 中缺失 0 个；快照反而比该本地源码多 11 个较新路由定义。
- 快照 3,251 个路由在 canonical catalog 中缺失 0 个；canonical catalog 共保留 3,252 个不同 RSSHub 路由，额外 1 个是 Pip Studio 自维护的微博新闻热搜路由。
- 3,251 个基础路由中，2,281 个是需要用户填写参数的路由模板；970 个是无路由参数的固定能力，其中 957 个可直接订阅，13 个需要 RSSHub 服务端账号、Cookie 或令牌配置后才能启用。
- canonical catalog 与开发库的 10,081 个渠道 ID 完全一致，没有缺失或多余记录。已有 26 个 RSSHub 固定路由经过真实抓取验证后安全切换到同频道官方 Feed；这些是保留渠道身份的运行时修复，不应回退为 RSSHub。
- 本轮没有修改渠道目录、SQL 或数据库。此前 6,963 条无参数渠道的可用性覆盖文件 SHA-256 仍为 `0b6e8751f5a5f12dd8d72d71bc50f5e45844308dc247db3be890a8c2c98ea476`。

## 后续治理

失败渠道不删除。后台按 `paused`、`restricted`、`disabled` 和原因码治理；只有重新通过生产抓取验证的固定频道才能恢复到直接订阅目录。当前剩余项不是永久宣判“无法修复”：上游恢复、官网迁移到新 Feed、RSSHub 路由修复或补齐服务端凭据后都可以重新验证恢复。但现阶段 379 条已经完成多轮真实抓取、长超时复验和可替代原生 Feed 筛查，不能靠继续增加超时或替换成语义不一致的站点 Feed 假装修复。
