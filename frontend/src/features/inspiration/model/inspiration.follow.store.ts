import { defineStore } from "pinia";

import {
  cancelInspirationFollow,
  createInspirationFollow,
  listInspirationFollows,
  updateInspirationFollow,
} from "../api/subscription.api";
import type {
  InspirationContentType,
  InspirationFollow,
  InspirationTargetId,
  InspirationSubscriptionSettings,
} from "../api";

interface FollowRequest {
  promise: Promise<InspirationFollow[]>;
  workspaceKey: string;
}

interface InspirationFollowState {
  follows: InspirationFollow[];
  followsError: string;
  followsLoaded: boolean;
  followsLoading: boolean;
  workspaceKey: string;
}

const followRequests = new WeakMap<object, FollowRequest>();

function errorMessage(error: unknown, fallback: string) {
  return error instanceof Error && error.message ? error.message : fallback;
}

function sortFollows(follows: InspirationFollow[]) {
  follows.sort((left, right) => {
    if (left.pinned !== right.pinned) return left.pinned ? -1 : 1;
    if (left.sortWeight !== right.sortWeight) return left.sortWeight - right.sortWeight;
    return String(left.followId).localeCompare(String(right.followId));
  });
}

/** 当前 Workspace 的收藏平台、订阅频道和菜单状态。 */
export const useInspirationFollowStore = defineStore("inspiration-follow", {
  state: (): InspirationFollowState => ({
    follows: [],
    followsError: "",
    followsLoaded: false,
    followsLoading: false,
    workspaceKey: "",
  }),
  actions: {
    /** 切换 Workspace 时清理关注菜单和请求状态。 */
    activateWorkspace(workspaceKey: string) {
      if (workspaceKey === this.workspaceKey) return;
      this.$reset();
      this.workspaceKey = workspaceKey;
    },

    /** 加载当前用户所有收藏和订阅。 */
    async loadFollows(force = false) {
      if (!force && this.followsLoaded) return this.follows;
      const currentRequest = followRequests.get(this);
      if (currentRequest?.workspaceKey === this.workspaceKey) {
        return currentRequest.promise;
      }

      const requestedWorkspaceKey = this.workspaceKey;
      this.followsLoading = true;
      this.followsError = "";
      const request = listInspirationFollows()
        .then((follows) => {
          if (this.workspaceKey === requestedWorkspaceKey) {
            this.replaceFollows(follows);
            this.followsLoaded = true;
          }
          return follows;
        })
        .catch((error) => {
          if (this.workspaceKey === requestedWorkspaceKey) {
            this.followsError = errorMessage(error, "关注和订阅加载失败");
          }
          throw error;
        })
        .finally(() => {
          const activeRequest = followRequests.get(this);
          if (activeRequest?.promise === request) {
            followRequests.delete(this);
          }
          if (this.workspaceKey === requestedWorkspaceKey) {
            this.followsLoading = false;
          }
        });
      followRequests.set(this, { promise: request, workspaceKey: requestedWorkspaceKey });
      return request;
    },

    /** 关注一个平台或渠道，并更新共享菜单。 */
    async followTarget(
      targetType: "platform" | "channel",
      targetId: InspirationTargetId,
      followScene: "hotlist" | "subscription",
      inspirationType?: InspirationContentType | "hotlist",
      settings?: InspirationSubscriptionSettings
    ) {
      const workspaceKey = this.workspaceKey;
      const follow = await createInspirationFollow({
        ...settings,
        followScene,
        targetType,
        targetId,
        inspirationType,
      });
      if (workspaceKey === this.workspaceKey) this.upsertFollow(follow);
      return follow;
    },

    /** 取消一个收藏或订阅，并返回被移除的关注记录。 */
    async cancelFollow(followId: InspirationTargetId) {
      const workspaceKey = this.workspaceKey;
      await cancelInspirationFollow(followId);
      if (workspaceKey !== this.workspaceKey) return;
      const removed = this.follows.find((item) => String(item.followId) === String(followId));
      this.follows = this.follows.filter((item) => String(item.followId) !== String(followId));
      return removed;
    },

    /** 更新关注项置顶状态。 */
    async setFollowPinned(followId: InspirationTargetId, pinned: boolean) {
      const workspaceKey = this.workspaceKey;
      const follow = await updateInspirationFollow({ followId, pinned });
      if (workspaceKey === this.workspaceKey) this.upsertFollow(follow);
    },

    /** 将现有 RSS 订阅移动到另一个用户灵感类型。 */
    async moveSubscription(followId: InspirationTargetId, inspirationType: InspirationContentType) {
      const workspaceKey = this.workspaceKey;
      const follow = await updateInspirationFollow({ followId, inspirationType });
      if (workspaceKey === this.workspaceKey) this.upsertFollow(follow);
      return follow;
    },

    async updateSubscription(
      followId: InspirationTargetId,
      inspirationType: InspirationContentType,
      settings: InspirationSubscriptionSettings
    ) {
      const workspaceKey = this.workspaceKey;
      const follow = await updateInspirationFollow({ followId, inspirationType, ...settings });
      if (workspaceKey === this.workspaceKey) this.upsertFollow(follow);
      return follow;
    },

    /** 返回指定类型的 active 订阅。 */
    subscriptionsByType(type: InspirationContentType | "") {
      return this.follows.filter(
        (item) => item.followScene === "subscription" && (!type || item.inspirationType === type)
      );
    },

    /** 使用后端返回的完整关注快照替换当前菜单。 */
    replaceFollows(follows: InspirationFollow[]) {
      this.follows = Array.isArray(follows) ? [...follows] : [];
      sortFollows(this.follows);
    },

    /** 新增或替换一个关注项，并保持菜单排序稳定。 */
    upsertFollow(follow: InspirationFollow) {
      const index = this.follows.findIndex((item) => String(item.followId) === String(follow.followId));
      if (index >= 0) {
        this.follows.splice(index, 1, follow);
      } else {
        this.follows.push(follow);
      }
      sortFollows(this.follows);
    },
  },
});
