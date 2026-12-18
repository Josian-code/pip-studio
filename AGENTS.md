# Pip Studio delivery and acceptance

Define the requested behavior and the observable result. Use [docs/README.md](docs/README.md) for the reading order, product boundaries and applicable architecture, backend, frontend and UI standards. Check interface contracts against controllers, callers and runtime behavior. Record contract changes in the existing documentation or implementation notes.

## Preserve project boundaries

- Keep Workspace ownership and member permissions, Command / Job / JobEvent / JobArtifact and PublishPackage / PublishAttempt / PublishAdapter semantics. Respect Redis, MinIO, multi-instance deployment and Agent Runtime constraints on sessions, remote filesystems, sandbox snapshots and skill repositories.
- Spring Boot serves APIs and static assets. Handle page refreshes in routing, static hosting or the gateway. Keep Java free of page redirects, forwards, ModelAndView, template rendering and SPA fallback.
- Preserve article, sticker-post, publish, settings and task flows. Refactors keep styling, copy, routes, request and response fields, events, NDJSON/SSE, uploads, downloads and Prompt behavior stable unless the task changes them. Finish normalization without legacy paths or wrappers unless a transition is requested.
- Use Vue 3 Composition API and `<script setup lang="ts">`. Keep initialization in `app`, composition in `pages`, shared feature state in `features/**/model` Pinia stores and `shared` independent of features and pages.
- Reuse project components, tokens, Tailwind utilities, GSAP, Spring Boot, MyBatis-Plus, Redis/Redisson and storage adapters where suitable. Explain material custom replacements. Check new dependencies for compatibility, maintenance, security, license and runtime or bundle cost.

## Verify the result

Exercise affected flows, correct regressions and rerun the checks. Report evidence and remaining gaps.

- Backend code changes run `mvn test` from the repository root.
- Frontend code changes run `npm run build` in `frontend/`. For broad cleanup run the relevant quality gates. Final normalization requires `npm run audit:final`, `npm run lint -- --max-warnings 0`, `npm run stylelint -- --max-warnings 0`, `npm run test` and `npm run build:backend`. Check static integration with `npm run build:backend` when deployment paths or assets change.
- Documentation-only changes verify references and consistency.
