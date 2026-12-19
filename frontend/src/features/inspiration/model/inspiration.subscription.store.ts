import { defineStore } from "pinia";
import { SubscriptionItemWindow } from "./subscription-item-window";

import {
  getInspirationSubscriptionDetail,
  listInspirationImageMedia,
  listInspirationSubscriptions,
  readAllInspirationChannels,
  readInspirationChannel,
} from "../api/subscription.api";
import type {
  InspirationImageMediaItem,
  InspirationImageMediaPage,
  InspirationSubscriptionPage,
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

type FeedWindowScope = "timeline" | "imageTimeline";
const feedWindows = new WeakMap<object, {
  timeline: SubscriptionItemWindow<InspirationSubscriptionItem>;
  imageTimeline: SubscriptionItemWindow<InspirationImageMediaItem>;
}>();
function windows(store: object) {
  let value = feedWindows.get(store);
  if (!value) {
    value = { timeline: new SubscriptionItemWindow(), imageTimeline: new SubscriptionItemWindow() };
    feedWindows.set(store, value);
  }
  return value;
}
function resetWindow(store: object, scope: FeedWindowScope) {
  const value = windows(store);
  value[scope].dispose();
  if (scope === "timeline") value.timeline = new SubscriptionItemWindow();
  else value.imageTimeline = new SubscriptionItemWindow();
}

type ItemPatch = { unread: boolean };

async function patchWindowItems(
  store: InspirationSubscriptionState,
  patch: ItemPatch,
  channelId?: InspirationTargetId,
  itemIds?: InspirationTargetId[]
) {
  const workspace = store.workspaceKey;
  const active = windows(store);
  const ids = itemIds && new Set(itemIds.map(String));
  const apply = <T extends InspirationSubscriptionItem | InspirationImageMediaItem>(item: T): T =>
    (channelId === undefined || String(item.channelId) === String(channelId))
      && (!ids || ids.has(String(item.itemId))) ? { ...item, ...patch } : item;
  if (store.subscriptionDetail) store.subscriptionDetail = apply(store.subscriptionDetail);
  await Promise.all([
    active.timeline.run(async () => {
      if (workspace !== store.workspaceKey) return;
      store.timeline = store.timeline.map(apply);
      await active.timeline.updateArchived(apply);
    }),
    active.imageTimeline.run(async () => {
      if (workspace !== store.workspaceKey) return;
      store.imageTimeline = store.imageTimeline.map(apply);
      await active.imageTimeline.updateArchived(apply);
    }),
  ]);
}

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
      resetWindow(this, "timeline");
      resetWindow(this, "imageTimeline");
      this.$reset();
      this.workspaceKey = workspaceKey;
    },

    /** 按当前页面状态重新加载订阅时间流。 */
    async loadTimeline(query: InspirationSubscriptionQuery = {}, initial?: InspirationSubscriptionPage) {
      resetWindow(this, "timeline");
      const feedWindow = windows(this).timeline;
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
        return await feedWindow.run(async () => {
          const page = initial ?? await listInspirationSubscriptions(query);
          if (isCurrentRequest(this, "timeline", requestVersion)) {
            this.timeline = Array.isArray(page.items) ? page.items : [];
            this.timelineHasMore = Boolean(page.hasMore);
            this.timelineLoadedMore = false;
            feedWindow.backendHasMore = Boolean(page.hasMore);
            this.timelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
            this.timelineNextCursorItemId = page.nextCursorItemId;
          }
          return page;
        });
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
      if (this.timelineLoading || this.timelineRefreshing || !this.timelineHasMore || (!this.timelineNextCursorItemId && !windows(this).timeline.hasNext)) {
        return;
      }
      const cursorFeedTime = this.timelineNextCursorFeedTime;
      const cursorItemId = this.timelineNextCursorItemId;
      const requestVersion = nextRequestVersion(this, "timeline");
      this.timelineLoading = true;
      this.timelineError = "";
      const feedWindow = windows(this).timeline;
      try {
        return await feedWindow.run(async () => {
          if (feedWindow.hasNext) {
            const restored = await feedWindow.next(this.timeline);
            if (isCurrentRequest(this, "timeline", requestVersion)) {
              this.timeline = restored;
              this.timelineHasMore = feedWindow.hasNext || feedWindow.backendHasMore;
            }
            return;
          }
          const page = await listInspirationSubscriptions({
            ...query,
            cursorFeedTime,
            cursorItemId,
          });
          if (isCurrentRequest(this, "timeline", requestVersion)) {
            const boundedItems = await feedWindow.append(mergeItems(this.timeline, Array.isArray(page.items) ? page.items : [], (item) =>
              String(item.itemId)
            ));
            if (!isCurrentRequest(this, "timeline", requestVersion)) return;
            this.timeline = boundedItems;
            feedWindow.backendHasMore = Boolean(page.hasMore);
            this.timelineHasMore = Boolean(page.hasMore);
            this.timelineLoadedMore = true;
            this.timelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
            this.timelineNextCursorItemId = page.nextCursorItemId;
          }
        });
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
      const feedWindow = windows(this).timeline;
      if (feedWindow.hasPrevious) {
        if (!options.silent) return this.loadTimeline(query);
        return;
      }
      const requestVersion = nextRequestVersion(this, "timeline");
      const preserveLoadedCursor = this.timelineLoadedMore || this.timeline.length > 0;
      const previousHasMore = this.timelineHasMore;
      const previousCursorFeedTime = this.timelineNextCursorFeedTime;
      const previousCursorItemId = this.timelineNextCursorItemId;
      this.timelineRefreshing = true;
      if (!options.silent) {
        this.timelineError = "";
      }
      try {
        return await feedWindow.run(async () => {
          const page = await listInspirationSubscriptions(query);
          if (isCurrentRequest(this, "timeline", requestVersion)) {
            const boundedItems = await feedWindow.prepend(mergeTimelineFirstPage(this.timeline, Array.isArray(page.items) ? page.items : []));
            if (!isCurrentRequest(this, "timeline", requestVersion)) return page;
            this.timeline = boundedItems;
            if (preserveLoadedCursor) {
              this.timelineHasMore = previousHasMore || feedWindow.hasNext;
              this.timelineNextCursorFeedTime = previousCursorFeedTime;
              this.timelineNextCursorItemId = previousCursorItemId;
            } else {
              feedWindow.backendHasMore = Boolean(page.hasMore);
              this.timelineHasMore = feedWindow.hasNext || Boolean(page.hasMore);
              this.timelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
              this.timelineNextCursorItemId = page.nextCursorItemId;
            }
          }
          return page;
        });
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
    async loadImageTimeline(query: InspirationImageMediaQuery = {}, initial?: InspirationImageMediaPage) {
      resetWindow(this, "imageTimeline");
      const feedWindow = windows(this).imageTimeline;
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
        return await feedWindow.run(async () => {
          const page = initial ?? await listInspirationImageMedia(query);
          if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
            this.imageTimeline = Array.isArray(page.items) ? page.items : [];
            this.imageTimelineHasMore = Boolean(page.hasMore);
            this.imageTimelineLoadedMore = false;
            feedWindow.backendHasMore = Boolean(page.hasMore);
            this.imageTimelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
            this.imageTimelineNextCursorItemId = page.nextCursorItemId;
            this.imageTimelineNextCursorMediaKey = String(page.nextCursorMediaKey || "");
          }
          return page;
        });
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
        (!this.imageTimelineNextCursorItemId && !windows(this).imageTimeline.hasNext)
      ) {
        return;
      }
      const requestVersion = nextRequestVersion(this, "imageTimeline");
      this.imageTimelineLoading = true;
      const feedWindow = windows(this).imageTimeline;
      try {
        return await feedWindow.run(async () => {
          if (feedWindow.hasNext) {
            const restored = await feedWindow.next(this.imageTimeline);
            if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
              this.imageTimeline = restored;
              this.imageTimelineHasMore = feedWindow.hasNext || feedWindow.backendHasMore;
            }
            return;
          }
          const page = await listInspirationImageMedia({
            ...query,
            cursorFeedTime: this.imageTimelineNextCursorFeedTime,
            cursorItemId: this.imageTimelineNextCursorItemId,
            cursorMediaKey: this.imageTimelineNextCursorMediaKey,
          });
          if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
            const boundedItems = await feedWindow.append(mergeItems(
              this.imageTimeline,
              Array.isArray(page.items) ? page.items : [],
              (item) => `${item.itemId}:${item.media.mediaKey}`
            ));
            if (!isCurrentRequest(this, "imageTimeline", requestVersion)) return;
            this.imageTimeline = boundedItems;
            feedWindow.backendHasMore = Boolean(page.hasMore);
            this.imageTimelineHasMore = Boolean(page.hasMore);
            this.imageTimelineLoadedMore = true;
            this.imageTimelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
            this.imageTimelineNextCursorItemId = page.nextCursorItemId;
            this.imageTimelineNextCursorMediaKey = String(page.nextCursorMediaKey || "");
          }
        });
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
      const feedWindow = windows(this).imageTimeline;
      if (feedWindow.hasPrevious) {
        if (!options.silent) return this.loadImageTimeline(query);
        return;
      }
      const requestVersion = nextRequestVersion(this, "imageTimeline");
      const preserveLoadedCursor = this.imageTimelineLoadedMore || this.imageTimeline.length > 0;
      const previousHasMore = this.imageTimelineHasMore;
      const previousCursorFeedTime = this.imageTimelineNextCursorFeedTime;
      const previousCursorItemId = this.imageTimelineNextCursorItemId;
      const previousCursorMediaKey = this.imageTimelineNextCursorMediaKey;
      this.imageTimelineRefreshing = true;
      if (!options.silent) this.timelineError = "";
      try {
        return await feedWindow.run(async () => {
          const page = await listInspirationImageMedia(query);
          if (isCurrentRequest(this, "imageTimeline", requestVersion)) {
            const boundedItems = await feedWindow.prepend(mergeImageTimelineFirstPage(
              this.imageTimeline,
              Array.isArray(page.items) ? page.items : []
            ));
            if (!isCurrentRequest(this, "imageTimeline", requestVersion)) return page;
            this.imageTimeline = boundedItems;
            if (preserveLoadedCursor) {
              this.imageTimelineHasMore = previousHasMore || feedWindow.hasNext;
              this.imageTimelineNextCursorFeedTime = previousCursorFeedTime;
              this.imageTimelineNextCursorItemId = previousCursorItemId;
              this.imageTimelineNextCursorMediaKey = previousCursorMediaKey;
            } else {
              feedWindow.backendHasMore = Boolean(page.hasMore);
              this.imageTimelineHasMore = feedWindow.hasNext || Boolean(page.hasMore);
              this.imageTimelineNextCursorFeedTime = String(page.nextCursorFeedTime || "");
              this.imageTimelineNextCursorItemId = page.nextCursorItemId;
              this.imageTimelineNextCursorMediaKey = String(page.nextCursorMediaKey || "");
            }
          }
          return page;
        });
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

    /** 靠近当前窗口顶部时恢复上一段历史，不增加响应式数组上限。 */
    async restorePreviousWindow(scope: FeedWindowScope) {
      const feedWindow = windows(this)[scope];
      if (!feedWindow.hasPrevious || this[`${scope}Loading`] || this[`${scope}Refreshing`]) return;
      const version = nextRequestVersion(this, scope);
      this[`${scope}Loading`] = true;
      try {
        return await feedWindow.run(async () => {
          if (scope === "timeline") {
            const items = await windows(this).timeline.previous(this.timeline);
            if (isCurrentRequest(this, scope, version)) this.timeline = items;
          } else {
            const items = await windows(this).imageTimeline.previous(this.imageTimeline);
            if (isCurrentRequest(this, scope, version)) this.imageTimeline = items;
          }
          if (isCurrentRequest(this, scope, version)) this[`${scope}HasMore`] = true;
        });
      } catch (error) {
        if (isCurrentRequest(this, scope, version)) this.timelineError = errorMessage(error, "订阅历史加载失败");
      } finally {
        if (isCurrentRequest(this, scope, version)) this[`${scope}Loading`] = false;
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
          return detail;
        }
        return null;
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

    async markItemRead(channelId: InspirationTargetId, itemId: InspirationTargetId, unread = false) {
      const workspaceKey = this.workspaceKey;
      const follow = unread
        ? await readInspirationChannel(channelId, itemId, true)
        : await readInspirationChannel(channelId, itemId);
      if (workspaceKey !== this.workspaceKey) return;
      useInspirationFollowStore().upsertFollow(follow);
      await patchWindowItems(this, { unread }, channelId, [itemId]);
    },

    async markAllRead(channelId?: InspirationTargetId, itemIds?: InspirationTargetId[]) {
      if (itemIds && !itemIds.length) return;
      const workspaceKey = this.workspaceKey;
      const follows = itemIds
        ? await readAllInspirationChannels(channelId, itemIds)
        : await readAllInspirationChannels(channelId);
      if (workspaceKey !== this.workspaceKey) return;
      useInspirationFollowStore().replaceFollows(follows);
      await patchWindowItems(this, { unread: false }, channelId, itemIds);
    },
  },
});
