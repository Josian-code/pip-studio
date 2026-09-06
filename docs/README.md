# Pip Studio 文档入口

## 1. 文档定位

本文是 `docs/` 目录的阅读入口。当前 `docs/` 只保留：

- `docs/README.md`
- `docs/product-planning/`

`docs/product-planning/` 是一组独立的产品规划、系统架构和前后端执行规范文档。除本文和 `product-planning` 目录外，不再维护其他 `docs/` 文档。

## 2. 文档关系

| 文档 | 定位 | 用途 |
| --- | --- | --- |
| `docs/product-planning/01-产品总规划.md` | 产品总规划 | 定义产品使命、目标用户、核心价值、业务闭环、产品边界和长期目标 |
| `docs/product-planning/02-系统架构设计.md` | 产品落地指导说明书 | 把产品总规划落到业务对象、模块边界、事实归属、执行链路、技术选型和部署口径 |
| `docs/product-planning/03-v1.2.0产品交互方案.md` | v1.2.0 产品交互方案 | 定义现有 MVP 能力的交互重组、创作启动器、微信场景、灵感、作品、素材和发布包边界 |
| `docs/product-planning/04-门户设计方案.md` | 门户设计方案 | 定义公共门户的定位、页面结构、内容叙事、视觉质感、交互动效、图片资产和前端落地边界 |
| `docs/product-planning/05-后端开发规范.md` | 后端执行约束标准 | 在系统架构指导下约束后端目录、分层、接口、数据、外部集成、审计、多实例和测试写法 |
| `docs/product-planning/06-前端开发规范.md` | 前端执行约束标准 | 在系统架构指导下约束前端目录、Feature、页面、状态、API、路由、构建和 static 输出写法 |
| `docs/product-planning/07-前端UI规范.md` | 前端 UI 规范 | 约束工作台菜单、标题、卡片、顶部栏、未完成功能和视觉层级 |
| `docs/product-planning/23-灵感资讯选题后台管理设计方案.md` | 灵感资讯选题后台管理产品需求规格说明书 | 从后台管理员任务出发，定义运行总览、平台管理、渠道管理和系统配置的页面、字段、筛选、操作、流程、权限、异常和验收规格，并以当前真实代码和数据口径作为实施边界 |
| `docs/product-planning/08-热点模块详细设计与实现文档.md` | 热点模块详细设计与实现文档 | 以当前代码和 SQL 为准，统一说明热点模块的产品边界、11 张表、渠道目录、四种采集模式、调度、幂等、Heat V8、热榜和订阅查询、五种内容阅读、RSS 来源扩展、WebSub、后台治理及部署运维 |
| `docs/product-planning/09-热点热度计算稳定性与性能优化方案.md` | 热点热度计算优化实施说明 | 记录已落地的采集快路径、增量重算、掉榜衰减、排名物化、并发控制、数据库优化和部署验收口径 |
| `docs/product-planning/25-AI生图场景模板方案.md` | AI 生图场景模板方案 | 定义系统预置图片场景、AI 创作生图入口、图片灵感入口、模板对象边界和原型交互 |
| `docs/product-planning/26-灵感后台渠道新增与编辑功能方案.md` | 灵感后台渠道管理专项方案 | RSS 地址、OPML、HTML 转 RSS 新增；全部存量类型编辑；渠道详情、当前事实、历史批次、观测条目与热度趋势，以及实施和验收边界 |

核心关系：

- 产品总规划回答“为什么做、服务谁、最终产品是什么”。
- 系统架构设计回答“产品能力落到哪些业务对象、模块、事实、执行链路和技术边界”。
- 智能执行的产品口径在产品总规划中定义，架构落地口径在系统架构设计中定义。
- 后端、前端、UI 规范回答“AI 按什么约束写代码和界面”。
- 08 号文档是热点模块当前实现的唯一详细设计；23 号文档是资讯选题后台的产品需求和验收规格。
- 26 号文档是后台渠道管理的专项方案；新增、编辑、列表、详情的当前产品规则优先于 23 号文档中的旧版流程，当前实现事实仍以代码、Schema 和 08 号文档为准。
- 09 号文档是热点热度计算稳定性与性能优化的已实施说明；涉及热度计算和调度时，与 08 号文档共同解释当前真实代码，代码和 schema 优先。
- AI 是工具人：先按产品总规划和系统架构判断做什么、归谁管、走什么链路，再按对应执行约束标准落地。

## 3. 默认阅读顺序

所有任务先读：

1. `docs/README.md`

涉及产品目标、产品定位、目标用户、业务闭环或产品边界：

1. `docs/product-planning/01-产品总规划.md`

涉及业务架构、模块边界、事实归属、执行链路、技术选型或部署口径：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`

涉及 AgentScope、智能执行、Local Worker、Codex / Claude Code、本地智能体、执行器调度或高级自动化：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`

涉及 v1.2.0 产品交互、现有 MVP 功能重组、创作入口、灵感入口、作品、素材或发布包体验：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/03-v1.2.0产品交互方案.md`

涉及后端代码或后端工程规范：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/05-后端开发规范.md`

涉及全球热点、平台资讯采集、行业分类、趋势跟踪或灵感热点数据中台：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/05-后端开发规范.md`
4. `docs/product-planning/08-热点模块详细设计与实现文档.md`
5. `docs/product-planning/23-灵感资讯选题后台管理设计方案.md`（仅涉及后台信息架构和治理时）

涉及热点热度计算性能、重算稳定性、数据库 CPU 或衰减调度：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/05-后端开发规范.md`
4. `docs/product-planning/08-热点模块详细设计与实现文档.md`
5. `docs/product-planning/09-热点热度计算稳定性与性能优化方案.md`

涉及灵感后台新增渠道、编辑渠道、OPML 管理导入、后台网页转 RSS 或渠道字段维护边界：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/05-后端开发规范.md`
4. `docs/product-planning/06-前端开发规范.md`
5. `docs/product-planning/08-热点模块详细设计与实现文档.md`
6. `docs/product-planning/23-灵感资讯选题后台管理设计方案.md`
7. `docs/product-planning/26-灵感后台渠道新增与编辑功能方案.md`

涉及灵感热点前台代码整理、Service 收敛、前端 Runtime 拆分或代码清理：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/05-后端开发规范.md`
4. `docs/product-planning/06-前端开发规范.md`
5. `docs/product-planning/08-热点模块详细设计与实现文档.md`

涉及前端代码或前端工程规范：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/06-前端开发规范.md`

涉及前端视觉、布局、菜单、工作区标题、卡片层级或 UI 一致性：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/06-前端开发规范.md`
4. `docs/product-planning/07-前端UI规范.md`

涉及 AI 生图、系统预置图片场景、图片灵感到创作的模板复用：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/03-v1.2.0产品交互方案.md`
4. `docs/product-planning/06-前端开发规范.md`
5. `docs/product-planning/07-前端UI规范.md`
6. `docs/product-planning/25-AI生图场景模板方案.md`

涉及公共门户、首页、视觉风格、滚动动效或首次进入体验：

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/04-门户设计方案.md`
4. `docs/product-planning/06-前端开发规范.md`

涉及门户配图、图片生成、图片尺寸或图片验收：

1. `docs/product-planning/04-门户设计方案.md`


## 4. 执行原则

- 不清楚业务归属时，回到 `02-系统架构设计.md`。
- 不清楚后端写法时，回到 `05-后端开发规范.md`。
- 不清楚前端写法时，回到 `06-前端开发规范.md`。
- 不清楚公共门户、首页、视觉风格、滚动动效或首次进入体验时，回到 `04-门户设计方案.md`。
- 不清楚门户配图、图片尺寸、提示词或图片验收时，回到 `04-门户设计方案.md`。
- 产品目标和长期边界以 `01-产品总规划.md` 为准。

## 5. 核心不变量

后续任何代码和文档任务都不能破坏：

- `Workspace` 是 SaaS 租户、运营组织和业务资产归属边界。
- `User` 是登录身份、成员和操作者；业务数据隔离不能只依赖 `userId`。
- `Workspace owns data.`
- `User performs actions.`
- 页面按钮、Agent、定时任务、开放接口触发的同一业务动作，必须进入同一套业务服务、权限、额度、风险、状态机和审计链路。
- 前后端完全分离；后端只提供 API、流式接口、文件接口、受控资源接口和 static 资源承载。
- 前端生产打包产物可以放入后端 `src/main/resources/static` 或其子目录共享 Web 容器。
- 后端不写页面渲染、`redirect`、`forward`、模板页面或 Controller 级 SPA fallback。

## 6. 文档维护规则

- `docs/` 根目录只保留本文。
- 新增产品规划、架构或规范文档必须放入 `docs/product-planning/`。
- 不再新增或引用 `docs/` 根目录下的其他 Markdown 文档。
- 删除或移动文档后，必须同步更新本文中的阅读顺序和文档清单。
- 文档-only 修改不需要运行构建或测试，但必须检查引用路径是否存在。
