import { createRouter, createWebHashHistory } from "vue-router";

import { setupRouterChunkRecovery } from "./chunkRecovery";
import { setupRouterGuards } from "./guards";
import { routes } from "./routes";

const router = createRouter({
  history: createWebHashHistory(import.meta.env.BASE_URL),
  routes,
});

setupRouterGuards(router);
setupRouterChunkRecovery(router);

export default router;
