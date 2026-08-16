# Pip Studio 管理台上游说明

- 上游项目：`vbenjs/vue-vben-admin`
- 上游版本：`v5.7.0`
- 上游应用：`apps/web-antd`
- 许可证：MIT，原始许可证见 `LICENSE`

`web-admin/` 是独立运行和独立构建的官方 Vben workspace。管理台直接使用
Vben 的 `BasicLayout`、菜单、标签页、面包屑、全局搜索、偏好设置、主题、
语言、时区、全屏、通知、锁屏和用户菜单，不从 Vben 中抽取组件到 C 端
`frontend/`，也不维护仿制壳层。

项目只在官方扩展点接入 Pip Studio：

- `apps/web-antd/src/router/`：管理台菜单和业务路由；
- `apps/web-antd/src/api/`、`src/store/`：现有登录态和后端 API 协议；
- `apps/web-antd/src/views/inspiration/`：灵感管理业务页面；
- `apps/web-antd/src/preferences.ts`：应用名称、默认首页和品牌资源。

本地热开发时，Vben 使用 `/pip/admin-dev/` 作为开发 base，并由 C 端 Vite
同源代理到 `5666`。浏览器应从 C 端点击“管理台”，或访问 C 端 origin 下的
`/pip/admin-dev/#/admin/inspiration/news/overview`；不要直接切换到 `5666`
端口，否则浏览器会因为 origin 不同而无法共享 `pip-studio:auth-token`。
生产入口保持 `/pip/admin/index.html#/admin/inspiration/news/**`。

为避免把无关示例应用带入业务仓库，保留了 `web-antd` 实际依赖的官方
`packages/`、`internal/` 和 `scripts/` workspace，移除了其他 UI 示例应用、
Mock 后端、文档站和 playground。禁止把这些 workspace 包再次复制进
`frontend/src/vendor`。
