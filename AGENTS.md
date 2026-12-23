# Repository Working Rules

## Required Reading

Before changing code or docs, read `docs/README.md` first. It defines the current documentation set, reading order, and execution boundaries.

For product architecture or platform-module work, read these in order:

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`

For backend work, read:

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/05-后端开发规范.md`

For frontend work, read:

1. `docs/product-planning/01-产品总规划.md`
2. `docs/product-planning/02-系统架构设计.md`
3. `docs/product-planning/06-前端开发规范.md`

If `docs/contracts/` does not exist, do not invent contract files. For interface work, derive the current contract from real Controller code, frontend API calls, and runtime behavior, then add the minimum needed contract note or implementation summary.

## Engineering Reuse Rules

Prefer mature existing project capabilities over hand-rolled implementations.

- For common technical problems, first check the current project dependencies, framework APIs, well-maintained open-source packages, and official documentation before writing custom code.
- Frontend motion should use GSAP or existing animation utilities when they fit the interaction. Do not recreate scroll scrub, pinning, reveal, timeline, easing, or gesture animation logic by hand unless the existing tools cannot express the behavior cleanly.
- Frontend layout and styling should use existing CSS, Tailwind CSS tokens/utilities, component-library APIs, and project components where practical. Do not duplicate component behavior or create parallel style systems.
- Backend implementation should reuse Spring Boot, MyBatis-Plus, Redis/Redisson, MinIO/object-storage abstractions, existing common/config infrastructure, module services, adapters, and utility boundaries before adding new custom helpers.
- Add a new dependency only after checking project fit: maintenance activity, security, license, bundle/runtime cost, TypeScript/Java compatibility, and whether the existing stack already covers the need.
- Keep code concise, efficient, and maintainable. Avoid bulky duplicated logic, cross-module shortcuts, and broad shared code that makes later module or page replacement risky.
- If a mature tool or existing project abstraction is unsuitable, document the reason in code or implementation notes before adding custom logic.

## Frontend Work

Before changing anything under `frontend/`, read and follow `docs/product-planning/06-前端开发规范.md`. If the task changes visual style, layout, component quality, motion, or UI review`.

Frontend refactors must not change user-visible features, visual styling, route paths, request parameters, response fields, task events, NDJSON/SSE protocols, upload/download behavior, Prompt behavior, or user-facing copy unless the user explicitly asks for that behavior change.

New frontend code should follow the current convention:

- Vue 3 + Composition API.
- New Vue SFCs use `<script setup lang="ts">`.
- Shared cross-component state uses Pinia stores owned by the relevant `features/**/model` module.
- `app` owns initialization, providers, router, layout, plugins, config, and global styles.
- `pages` stay thin and only compose feature capabilities.
- `shared` must not depend on business features or pages.

Use `npm run build` from `frontend/` as the current minimum frontend validation command unless the change is documentation-only. For broader frontend cleanup, also run the project quality gates that exist in `frontend/package.json`, such as lint, stylelint, test, and backend static build scripts.

## Frontend Normalization Work

The frontend normalization target is final project quality, not a temporary MVP compatibility layer. Do not preserve old import paths, old feature directories, old UI framework naming, or compatibility wrappers unless the user explicitly asks for a transitional strategy.

Do not delete or break existing article, sticker-post, publish, settings, or task functionality for the sake of refactoring. Platform-module work must preserve:

- Workspace boundary and member permissions.
- Command / Job / JobEvent / JobArtifact semantics.
- PublishPackage / PublishAttempt / PublishAdapter semantics.
- Redis / MinIO / multi-instance deployment constraints.
- Agent Runtime production constraints for session, remote filesystem, sandbox snapshot, and skill repository.

Backend changes should run `mvn test` when practical. Frontend code changes should run `npm run build` from `frontend/`; final normalization changes should additionally run `npm run audit:final`, `npm run lint -- --max-warnings 0`, `npm run stylelint -- --max-warnings 0`, `npm run test`, and `npm run build:backend`.

Backend must remain API-only for product behavior. The MVP deploys frontend static assets and backend APIs in the same Spring Boot Web container through Spring Boot's default static resource handling. Do not add backend redirects, forwards, `ModelAndView`, template rendering, or SPA fallback for frontend pages. Frontend refresh behavior must be handled by the frontend routing mode, static deployment, gateway, or Nginx, not backend Java code.
