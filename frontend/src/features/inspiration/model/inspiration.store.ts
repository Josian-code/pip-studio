import { defineStore } from "pinia";

import type { InspirationTargetId } from "../api";
import { useInspirationDiscoveryStore } from "./inspiration.discovery.store";
import { useInspirationFollowStore } from "./inspiration.follow.store";
import { useInspirationSubscriptionStore } from "./inspiration.subscription.store";

interface InspirationState {
  workspaceKey: string;
}

/**
 * 灵感模块 Workspace 协调器。
 *
 * 这里只维护跨页面的租户边界；关注、订阅内容和发现目录由各自 Store 管理。
 */
export const useInspirationStore = defineStore("inspiration", {
  state: (): InspirationState => ({
    workspaceKey: "",
  }),
  actions: {
    /** 切换 Workspace，并清理所有灵感业务 Store 中的租户数据和在途请求。 */
    activateWorkspace(workspaceId: InspirationTargetId | null | undefined) {
      const nextWorkspaceKey = String(workspaceId ?? "").trim();
      if (nextWorkspaceKey === this.workspaceKey) return;

      this.workspaceKey = nextWorkspaceKey;
      useInspirationFollowStore().activateWorkspace(nextWorkspaceKey);
      useInspirationSubscriptionStore().activateWorkspace(nextWorkspaceKey);
      useInspirationDiscoveryStore().activateWorkspace(nextWorkspaceKey);
    },
  },
});
