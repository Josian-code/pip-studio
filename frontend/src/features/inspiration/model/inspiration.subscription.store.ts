import { defineStore } from "pinia";

import {
  getInspirationSubscriptionDetail,
  listInspirationImageMedia,
  listInspirationSubscriptions,
  readAllInspirationChannels,
  readInspirationChannel,
} from "../api/subscription.api";
import type {
  InspirationImageMediaItem,
  InspirationImageMediaQuery,
  InspirationSubscriptionDetail,
  InspirationSubscriptionItem,
  InspirationSubscriptionQuery,
  InspirationTargetId,
} from "../api";
import { useInspirationFollowStore } from "./inspiration.follow.store";

type RequestScope = "timeline" | "imageTimeline" | "detail";

interface TimelineRefreshOptions {
  silent?: boolean | undefined;
}

interface InspirationSubscriptionState {
  imageTimeline: InspirationImageMediaItem[];
  imageTimelineHasMore: boolean;
  imageTimelineLoadedMore: boolean;
  imageTimelineLoading: boolean;
  imageTimelineNextCursorFeedTime: string;
  imageTimelineNextCursorItemId?: InspirationTargetId | undefined;
  imageTimelineNextCursorMediaKey: string;
  imageTimelineRefreshing: boolean;
  subscriptionDetail: InspirationSubscriptionDetail | null;
  subscriptionDetailError: string;
  subscriptionDetailLoading: boolean;
  timeline: InspirationSubscriptionItem[];
  timelineError: string;
  timelineHasMore: boolean;
  timelineLoadedMore: boolean;
  timelineLoading: boolean;
  timelineNextCursorFeedTime: string;
  timelineNextCursorItemId?: InspirationTargetId | undefined;
  timelineRefreshing: boolean;
  workspaceKey: string;
}

const requestVersions = new WeakMap<object, Partial<Record<RequestScope, number>>>();

function nextRequestVersion(store: object, scope: RequestScope) {
  const versions = requestVersions.get(store) || {};
  const version = (versions[scope] || 0) + 1;
  versions[scope] = version;
  requestVersions.set(store, versions);
  return version;
}

function isCurrentRequest(store: object, scope: RequestScope, version: number) {
  return requestVersions.get(store)?.[scope] === version;
}

function invalidateRequests(store: object) {
  (["timeline", "imageTimeline", "detail"] satisfies RequestScope[]).forEach((scope) => {
    nextRequestVersion(store, scope);
  });
}

function errorMessage(error: unknown, fallback: string) {
  return error instanceof Error && error.message ? error.message : fallback;
}

function mergeItems<T>(currentItems: T[], nextItems: T[], itemKey: (item: T) => string) {
  const merged = new Map<string, T>();
  currentItems.forEach((item) => merged.set(itemKey(item), item));
  nextItems.forEach((item) => merged.set(itemKey(item), item));
  return Array.from(merged.values());
}

function mergeTimelineFirstPage(
  currentItems: InspirationSubscriptionItem[],
  refreshedItems: InspirationSubscriptionItem[]
) {
  const seen = new Set<string>();
  return [...refreshedItems, ...currentItems].filter((item) => {
    const key = String(item.itemId);
    if (!key || seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}

function mergeImageTimelineFirstPage(
  currentItems: InspirationImageMediaItem[],
  refreshedItems: InspirationImageMediaItem[]
) {
  const seen = new Set<string>();
  return [...refreshedItems, ...currentItems].filter((item) => {
    const key = `${item.itemId}:${item.media.mediaKey}`;
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}

/** 订阅时间流、图片流、阅读详情和已读状态。 */
export const useInspirationSubscriptionStore = defineStore("inspiration-subscription", {
  state: (): InspirationSubscriptionState => ({
    imageTimeline: [],
    imageTimelineHasMore: false,
    imageTimelineLoadedMore: false,
    imageTimelineLoading: false,
    imageTimelineNextCursorFeedTime: "",
    imageTimelineNextCursorItemId: undefined,
    imageTimelineNextCursorMediaKey: "",
    imageTimelineRefreshing: false,
    subscriptionDetail: null,
    subscriptionDetailError: "",
    subscriptionDetailLoading: false,
    timeline: [],
    timelineError: "",
    timelineHasMore: false,
    timelineLoadedMore: false,
    timelineLoading: false,
    timelineNextCursorFeedTime: "",
    timelineNextCursorItemId: undefined,
    timelineRefreshing: false,
    workspaceKey: "",
  }),
  actions: {
    /** 切换 Workspace 时清理时间流、详情和在途请求。 */
    activateWorkspace(workspaceKey: string) {
      if (workspaceKey === this.workspaceKey) return;
      invalidateRequests(this);
      this.$reset();
      this.workspaceKey = workspaceKey;
    },

    /** 按当前页面状态重新加载订阅时间流。 */
    async loadTimeline(query: InspirationSubscriptionQuery = {}) {
      const requestVersion = nextRequestVersion(this, "timeline");
      this.timelineRefreshing = false;
      this.timelineLoading = true;
      this.timelineError = "";
      this.timeline = [];
      this.timelineHasMore = false;
      this.timelineLoadedMore = false;
      this.timelineNextCursorFeedTime = "";
      this.timelineNextCursorItemId = undefined;
      try {
        const page = await listInspirationSubscriptions(query);
        if (isCurrentRequest(this, "timeline", requestVersion)) {
          this.timeline = Array.isArray(page.items) ? page.items : [];
          this.timelineHasMore = Boolean(page.hasMore);
          this.timelineLoadedMore = false;
          this.timelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
          this.timelineNextCursorItemId = page.nextCursorItemId;
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "timeline", requestVersion)) {
          this.timeline = [];
          this.timelineLoadedMore = false;
          this.timelineError = errorMessage(error, "订阅内容加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "timeline", requestVersion)) {
          this.timelineLoading = false;
        }
      }
    },

    /** 加载下一页订阅时间流。 */
    async loadMoreTimeline(query: InspirationSubscriptionQuery = {}) {
      if (this.timelineLoading || this.timelineRefreshing || !this.timelineHasMore || !this.timelineNextCursorItemId) {
        return;
      }
      const cursorFeedTime = this.timelineNextCursorFeedTime;
      const cursorItemId = this.timelineNextCursorItemId;
      const requestVersion = nextRequestVersion(this, "timeline");
      this.timelineLoading = true;
      this.timelineError = "";
      try {
        const page = await listInspirationSubscriptions({
          ...query,
          cursorFeedTime,
          cursorItemId,
        });
        if (isCurrentRequest(this, "timeline", requestVersion)) {
          this.timeline = mergeItems(this.timeline, Array.isArray(page.items) ? page.items : [], (item) =>
            String(item.itemId)
          );
          this.timelineHasMore = Boolean(page.hasMore);
          this.timelineLoadedMore = true;
          this.timelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
          this.timelineNextCursorItemId = page.nextCursorItemId;
        }
      } catch (error) {
        if (isCurrentRequest(this, "timeline", requestVersion)) {
          this.timelineError = errorMessage(error, "更多订阅内容加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "timeline", requestVersion)) {
          this.timelineLoading = false;
        }
      }
    },

    /** 静默刷新当前订阅时间流第一页，并保留已经下滑加载的历史内容和游标。 */
    async refreshTimeline(query: InspirationSubscriptionQuery = {}, options: TimelineRefreshOptions = {}) {
      if (this.timelineLoading || this.timelineRefreshing) return;
      const requestVersion = nextRequestVersion(this, "timeline");
      const preserveLoadedCursor = this.timelineLoadedMore;
      const previousHasMore = this.timelineHasMore;
      const previousCursorFeedTime = this.timelineNextCursorFeedTime;
      const previousCursorItemId = this.timelineNextCursorItemId;
      this.timelineRefreshing = true;
      if (!options.silent) {
        this.timelineError = "";
      }
      try {
        const page = await listInspirationSubscriptions(query);
        if (isCurrentRequest(this, "timeline", requestVersion)) {
          this.timeline = mergeTimelineFirstPage(this.timeline, Array.isArray(page.items) ? page.items : []);
          if (preserveLoadedCursor) {
            this.timelineHasMore = previousHasMore;
            this.timelineNextCursorFeedTime = previousCursorFeedTime;
            this.timelineNextCursorItemId = previousCursorItemId;
          } else {
            this.timelineHasMore = Boolean(page.hasMore);
            this.timelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
            this.timelineNextCursorItemId = page.nextCursorItemId;
          }
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "timeline", requestVersion) && !options.silent) {
          this.timelineError = errorMessage(error, "订阅内容刷新失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "timeline", requestVersion)) {
          this.timelineRefreshing = false;
        }
      }
    },

    /** 按媒体单元加载图片订阅工作区。 */
    async loadImageTimeline(query: InspirationImageMediaQuery = {}) {
      const requestVersion = nextRequestVersion(this, "imageTimeline");
      this.imageTimelineRefreshing = false;
      this.imageTimelineLoading = true;
      this.timelineError = "";
      this.imageTimeline = [];
      this.imageTimelineHasMore = false;
      this.imageTimelineLoadedMore = false;
      this.imageTimelineNextCursorFeedTime = "";
      this.imageTimelineNextCursorItemId = undefined;
      this.imageTimelineNextCursorMediaKey = "";
      try {
        const page = await listInspirationImageMedia(query);
        if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
          this.imageTimeline = Array.isArray(page.items) ? page.items : [];
          this.imageTimelineHasMore = Boolean(page.hasMore);
          this.imageTimelineLoadedMore = false;
          this.imageTimelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
          this.imageTimelineNextCursorItemId = page.nextCursorItemId;
          this.imageTimelineNextCursorMediaKey = String(page.nextCursorMediaKey || "");
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
          this.imageTimeline = [];
          this.timelineError = errorMessage(error, "图片订阅加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
          this.imageTimelineLoading = false;
        }
      }
    },

    /** 加载下一页图片媒体单元。 */
    async loadMoreImageTimeline(query: InspirationImageMediaQuery = {}) {
      if (
        this.imageTimelineLoading ||
        this.imageTimelineRefreshing ||
        !this.imageTimelineHasMore ||
        !this.imageTimelineNextCursorItemId
      ) {
        return;
      }
      const requestVersion = nextRequestVersion(this, "imageTimeline");
      this.imageTimelineLoading = true;
      try {
        const page = await listInspirationImageMedia({
          ...query,
          cursorFeedTime: this.imageTimelineNextCursorFeedTime,
          cursorItemId: this.imageTimelineNextCursorItemId,
          cursorMediaKey: this.imageTimelineNextCursorMediaKey,
        });
        if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
          this.imageTimeline = mergeItems(
            this.imageTimeline,
            Array.isArray(page.items) ? page.items : [],
            (item) => `${item.itemId}:${item.media.mediaKey}`
          );
          this.imageTimelineHasMore = Boolean(page.hasMore);
          this.imageTimelineLoadedMore = true;
          this.imageTimelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
          this.imageTimelineNextCursorItemId = page.nextCursorItemId;
          this.imageTimelineNextCursorMediaKey = String(page.nextCursorMediaKey || "");
        }
      } catch (error) {
        if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
          this.timelineError = errorMessage(error, "更多图片订阅加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
          this.imageTimelineLoading = false;
        }
      }
    },

    /** 静默刷新图片媒体第一页，并保留已经下滑的历史游标。 */
    async refreshImageTimeline(query: InspirationImageMediaQuery = {}, options: TimelineRefreshOptions = {}) {
      if (this.imageTimelineLoading || this.imageTimelineRefreshing) return;
      const requestVersion = nextRequestVersion(this, "imageTimeline");
      const preserveLoadedCursor = this.imageTimelineLoadedMore;
      const previousHasMore = this.imageTimelineHasMore;
      const previousCursorFeedTime = this.imageTimelineNextCursorFeedTime;
      const previousCursorItemId = this.imageTimelineNextCursorItemId;
      const previousCursorMediaKey = this.imageTimelineNextCursorMediaKey;
      this.imageTimelineRefreshing = true;
      if (!options.silent) this.timelineError = "";
      try {
        const page = await listInspirationImageMedia(query);
        if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
          this.imageTimeline = mergeImageTimelineFirstPage(
            this.imageTimeline,
            Array.isArray(page.items) ? page.items : []
          );
          if (preserveLoadedCursor) {
            this.imageTimelineHasMore = previousHasMore;
            this.imageTimelineNextCursorFeedTime = previousCursorFeedTime;
            this.imageTimelineNextCursorItemId = previousCursorItemId;
            this.imageTimelineNextCursorMediaKey = previousCursorMediaKey;
          } else {
            this.imageTimelineHasMore = Boolean(page.hasMore);
            this.imageTimelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
            this.imageTimelineNextCursorItemId = page.nextCursorItemId;
            this.imageTimelineNextCursorMediaKey = String(page.nextCursorMediaKey || "");
          }
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "imageTimeline", requestVersion) && !options.silent) {
          this.timelineError = errorMessage(error, "图片订阅刷新失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
          this.imageTimelineRefreshing = false;
        }
      }
    },

    /** 按条目 ID 加载工作区内阅读详情。 */
    async loadSubscriptionDetail(itemId: InspirationTargetId) {
      const requestVersion = nextRequestVersion(this, "detail");
      this.subscriptionDetailLoading = true;
      this.subscriptionDetailError = "";
      try {
        const detail = await getInspirationSubscriptionDetail(itemId);
        if (isCurrentRequest(this, "detail", requestVersion)) {
          this.subscriptionDetail = detail;
        }
        return detail;
      } catch (error) {
        if (isCurrentRequest(this, "detail", requestVersion)) {
          this.subscriptionDetail = null;
          this.subscriptionDetailError = "该内容暂时无法查看";
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "detail", requestVersion)) {
          this.subscriptionDetailLoading = false;
        }
      }
    },

    /** 清理当前阅读详情。 */
    clearSubscriptionDetail() {
      nextRequestVersion(this, "detail");
      this.subscriptionDetail = null;
      this.subscriptionDetailError = "";
      this.subscriptionDetailLoading = false;
    },

    /** 推进单频道已读游标，并同步菜单和当前内容视图。 */
    async markItemRead(channelId: InspirationTargetId, itemId: InspirationTargetId) {
      const follow = await readInspirationChannel(channelId, itemId);
      useInspirationFollowStore().upsertFollow(follow);
      this.timeline = this.timeline.map((item) =>
        String(item.channelId) === String(channelId) && String(item.itemId) === String(itemId)
          ? { ...item, unread: false }
          : item
      );
      this.imageTimeline = this.imageTimeline.map((item) =>
        String(item.channelId) === String(channelId) && String(item.itemId) === String(itemId)
          ? { ...item, unread: false }
          : item
      );
      if (
        this.subscriptionDetail
        && String(this.subscriptionDetail.channelId) === String(channelId)
        && String(this.subscriptionDetail.itemId) === String(itemId)
      ) {
        this.subscriptionDetail.unread = false;
      }
    },

    /** 将单个频道或全部订阅按频道标记为已读。 */
    async markAllRead(channelId?: InspirationTargetId) {
      const follows = await readAllInspirationChannels(channelId);
      useInspirationFollowStore().replaceFollows(follows);
      this.timeline = this.timeline.map((item) =>
        channelId === undefined || String(item.channelId) === String(channelId) ? { ...item, unread: false } : item
      );
    },
  },
});
