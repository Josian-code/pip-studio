# Pip Studio Frontend

本目录是当前 Java 工程内的 Vue/Vite 前端。以后所有前端代码新增、修改和规范重构，都必须先按仓库规范执行。

## 必读文档

按顺序读取：

1. `../docs/README.md`
2. `../docs/product-planning/01-产品总规划.md`
3. `../docs/product-planning/02-系统架构设计.md`
4. `../docs/product-planning/06-前端开发规范.md`

涉及接口时，不再假设存在 `docs/contracts/`。如果该目录不存在，应从真实 Controller、前端 API 调用和运行时行为推导当前契约，再补最小实现说明或契约备注。

## 执行原则

- 不为重构改变功能点。
- 不为重构改变前端样式。
- 不为重构改变前后端接口路径、参数、返回字段或错误文案。
- 不为重构改变 NDJSON、SSE、任务事件、轮询、上传、下载和跳转语义。
- 新代码默认 TypeScript，新增 Vue SFC 使用 `<script setup lang="ts">`。
- 跨组件共享状态使用 Pinia，并放在对应 `features/**/model`。
- 这是全新系统规范化，不保留旧目录兼容层；迁移时同步更新引用并删除旧目录。
- `app` 只做应用初始化、router、provider、layout 和全局配置。
- `pages` 只做路由页面装配。
- `shared` 不依赖业务 feature。

## 当前验证命令

```bash
npm run build
```

前端大范围清理时，按 `package.json` 中已有质量脚本选择验证范围，例如 lint、typecheck、test、stylelint、build:backend。

## 受控残留

- `tsconfig.json` 暂保留 `skipLibCheck: true`：`skipLibCheck: false` 会被 Vite/Rollup 插件声明与 vue-router 实验类型声明在 `exactOptionalPropertyTypes` 下阻塞；项目自有声明仍由 `vue-tsc`、`audit:final` 和 `shared/types` 边界约束。
