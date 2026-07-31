import { defineStore } from "pinia";

import {
  cancelInspirationFollow,
  createCustomInspirationSubscription,
  createInspirationFollow,
  createTemplateInspirationSubscription,
  fetchInspirationSubscriptionContent,
  getInspirationSubscriptionContentStatus,
  getInspirationSubscriptionDetail,
  listInspirationDiscoveryCategories,
  listInspirationDiscoveryChannels,
  listInspirationDiscoveryPlatforms,
  listInspirationFollows,
  listInspirationImageMedia,
  listPopularInspirationDiscoveryChannels,
  listInspirationSubscriptions,
  readAllInspirationChannels,
  readInspirationChannel,
  searchInspirationDiscoveryPlatforms,
  updateInspirationFollow,
} from "../api/inspiration.api";
import type {
  InspirationContentType,
  InspirationCustomSubscriptionInput,
  InspirationDiscoveryCategory,
  InspirationDiscoveryChannel,
  InspirationDiscoveryChannelQuery,
  InspirationDiscoveryMode,
  InspirationDiscoveryPlatform,
  InspirationDiscoveryPlatformQuery,
  InspirationFollow,
  InspirationImageMediaItem,
  InspirationImageMediaQuery,
  InspirationSubscriptionDetail,
  InspirationSubscriptionItem,
  InspirationSubscriptionQuery,
  InspirationTargetId,
  InspirationTemplateSubscriptionInput,
} from "../api/inspiration.api";

interface FollowRequest {
  promise: Promise<InspirationFollow[]>;
  workspaceKey: string;
}

const followRequests = new WeakMap<object, FollowRequest>();

type RequestScope =
  | "timeline"
  | "imageTimeline"
  | "detail"
  | "content"
  | "discoveryCategories"
  | "discoveryPlatforms"
  | "discoveryChannels";

const requestScopes: RequestScope[] = [
  "timeline",
  "imageTimeline",
  "detail",
  "content",
  "discoveryCategories",
  "discoveryPlatforms",
  "discoveryChannels",
];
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

function invalidateRequests(store: object, scopes: RequestScope[] = requestScopes) {
  scopes.forEach((scope) => nextRequestVersion(store, scope));
}

interface DiscoveryLoadOptions {
  append?: boolean | undefined;
}

interface TimelineRefreshOptions {
  silent?: boolean | undefined;
}

function mergeDiscoveryItems<T>(currentItems: T[], nextItems: T[], itemKey: (item: T) => string) {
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
  const result: InspirationSubscriptionItem[] = [];
  [...refreshedItems, ...currentItems].forEach((item) => {
    const key = String(item.itemId);
    if (!key || seen.has(key)) return;
    seen.add(key);
    result.push(item);
  });
  return result;
}

function mergeImageTimelineFirstPage(
  currentItems: InspirationImageMediaItem[],
  refreshedItems: InspirationImageMediaItem[]
) {
  const seen = new Set<string>();
  const result: InspirationImageMediaItem[] = [];
  [...refreshedItems, ...currentItems].forEach((item) => {
    const key = `${item.itemId}:${item.media.mediaKey}`;
    if (seen.has(key)) return;
    seen.add(key);
    result.push(item);
  });
  return result;
}

interface InspirationState {
  discoveryCategories: InspirationDiscoveryCategory[];
  discoveryChannels: InspirationDiscoveryChannel[];
  discoveryChannelsHasMore: boolean;
  discoveryChannelsPlatformKey: string;
  discoveryChannelsPlatformName: string;
  discoveryChannelsPageNo: number;
  discoveryChannelsPageSize: number;
  discoveryChannelsTotal: number;
  discoveryError: string;
  discoveryLoading: boolean;
  discoveryPlatforms: InspirationDiscoveryPlatform[];
  discoveryPlatformsHasMore: boolean;
  discoveryPlatformsPageNo: number;
  discoveryPlatformsPageSize: number;
  discoveryPlatformsTotal: number;
  follows: InspirationFollow[];
  followsError: string;
  followsLoaded: boolean;
  followsLoading: boolean;
  imageTimeline: InspirationImageMediaItem[];
  imageTimelineHasMore: boolean;
  imageTimelineLoadedMore: boolean;
  imageTimelineLoading: boolean;
  imageTimelineNextCursorFeedTime: string;
  imageTimelineNextCursorItemId?: InspirationTargetId | undefined;
  imageTimelineNextCursorMediaKey: string;
  imageTimelineRefreshing: boolean;
  subscriptionContentError: string;
  subscriptionContentFetching: boolean;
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

function errorMessage(error: unknown, fallback: string) {
  return error instanceof Error && error.message ? error.message : fallback;
}

/**
 * 灵感关注、订阅时间流和发现目录共享状态。
 */
export const useInspirationStore = defineStore("inspiration", {
  state: (): InspirationState => ({
    discoveryCategories: [],
    discoveryChannels: [],
    discoveryChannelsHasMore: false,
    discoveryChannelsPlatformKey: "",
    discoveryChannelsPlatformName: "",
    discoveryChannelsPageNo: 1,
    discoveryChannelsPageSize: 20,
    discoveryChannelsTotal: 0,
    discoveryError: "",
    discoveryLoading: false,
    discoveryPlatforms: [],
    discoveryPlatformsHasMore: false,
    discoveryPlatformsPageNo: 1,
    discoveryPlatformsPageSize: 20,
    discoveryPlatformsTotal: 0,
    follows: [],
    followsError: "",
    followsLoaded: false,
    followsLoading: false,
    imageTimeline: [],
    imageTimelineHasMore: false,
    imageTimelineLoadedMore: false,
    imageTimelineLoading: false,
    imageTimelineNextCursorFeedTime: "",
    imageTimelineNextCursorItemId: undefined,
    imageTimelineNextCursorMediaKey: "",
    imageTimelineRefreshing: false,
    subscriptionContentError: "",
    subscriptionContentFetching: false,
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
    /** 切换 Workspace 时清理租户内关注、时间流和详情缓存。 */
    activateWorkspace(workspaceId: InspirationTargetId | null | undefined) {
      const nextWorkspaceKey = String(workspaceId ?? "").trim();
      if (nextWorkspaceKey === this.workspaceKey) return;
      invalidateRequests(this);
      this.$reset();
      this.workspaceKey = nextWorkspaceKey;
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
            this.follows = follows;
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
          this.timeline = mergeDiscoveryItems(this.timeline, Array.isArray(page.items) ? page.items : [], (item) =>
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
          this.imageTimeline = mergeDiscoveryItems(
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
          this.subscriptionDetailError = errorMessage(error, "订阅详情加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "detail", requestVersion)) {
          this.subscriptionDetailLoading = false;
        }
      }
    },

    /** 当前详情正文不足时提交原文补齐并短轮询终态。 */
    async ensureSubscriptionContent(itemId: InspirationTargetId) {
      const requestVersion = nextRequestVersion(this, "content");
      this.subscriptionContentFetching = true;
      this.subscriptionContentError = "";
      try {
        const submitted = await fetchInspirationSubscriptionContent(itemId);
        if (!isCurrentRequest(this, "content", requestVersion)) return submitted;
        if (this.subscriptionDetail && String(this.subscriptionDetail.itemId) === String(itemId)) {
          this.subscriptionDetail.contentStatus = submitted.contentStatus;
        }
        if (submitted.contentStatus === "ready") {
          await this.loadSubscriptionDetail(itemId);
          return submitted;
        }
        for (let attempt = 0; attempt < 12; attempt += 1) {
          const delaySeconds = Math.max(1, Math.min(3, submitted.retryAfterSeconds || 2));
          await new Promise((resolve) => window.setTimeout(resolve, delaySeconds * 1000));
          if (
            !isCurrentRequest(this, "content", requestVersion) ||
            !this.subscriptionDetail ||
            String(this.subscriptionDetail.itemId) !== String(itemId)
          ) {
            return submitted;
          }
          const status = await getInspirationSubscriptionContentStatus(itemId);
          if (!isCurrentRequest(this, "content", requestVersion)) return submitted;
          this.subscriptionDetail.contentStatus = status.contentStatus;
          this.subscriptionDetail.contentSource = status.contentSource;
          this.subscriptionDetail.contentQuality = status.contentQuality;
          this.subscriptionDetail.contentFetchedTime = status.contentFetchedTime;
          if (status.contentStatus !== "fetching") {
            await this.loadSubscriptionDetail(itemId);
            if (["blocked", "failed"].includes(status.contentStatus)) {
              this.subscriptionContentError =
                status.contentStatus === "blocked"
                  ? "原文受来源访问策略限制，当前展示已有摘要。"
                  : "原文补齐失败，当前展示已有摘要。";
            }
            return status;
          }
        }
        this.subscriptionContentError = "原文仍在后台补齐，可以稍后重新打开详情查看。";
        return submitted;
      } catch (error) {
        if (isCurrentRequest(this, "content", requestVersion)) {
          this.subscriptionContentError = errorMessage(error, "原文补齐失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "content", requestVersion)) {
          this.subscriptionContentFetching = false;
        }
      }
    },

    /** 清理当前阅读详情。 */
    clearSubscriptionDetail() {
      invalidateRequests(this, ["detail", "content"]);
      this.subscriptionDetail = null;
      this.subscriptionDetailError = "";
      this.subscriptionDetailLoading = false;
      this.subscriptionContentError = "";
      this.subscriptionContentFetching = false;
    },

    /** 查询 RSS 发现页的平台订阅类型。 */
    async loadDiscoveryCategories() {
      const requestVersion = nextRequestVersion(this, "discoveryCategories");
      this.discoveryLoading = true;
      this.discoveryError = "";
      try {
        const categories = await listInspirationDiscoveryCategories();
        if (isCurrentRequest(this, "discoveryCategories", requestVersion)) {
          this.discoveryCategories = Array.isArray(categories) ? categories : [];
        }
      } catch (error) {
        if (isCurrentRequest(this, "discoveryCategories", requestVersion)) {
          this.discoveryCategories = [];
          this.discoveryError = errorMessage(error, "订阅发现加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "discoveryCategories", requestVersion)) {
          this.discoveryLoading = false;
        }
      }
    },

    /** 按分类或搜索模式分页查询 RSS 平台。 */
    async loadDiscoveryPlatforms(
      mode: Extract<InspirationDiscoveryMode, "category" | "search">,
      query: InspirationDiscoveryPlatformQuery = {},
      options: DiscoveryLoadOptions = {}
    ) {
      const append = options.append === true;
      const requestVersion = nextRequestVersion(this, "discoveryPlatforms");
      this.discoveryLoading = true;
      this.discoveryError = "";
      try {
        const request = mode === "search" ? searchInspirationDiscoveryPlatforms : listInspirationDiscoveryPlatforms;
        const page = await request(query);
        if (isCurrentRequest(this, "discoveryPlatforms", requestVersion)) {
          const items = Array.isArray(page.items) ? page.items : [];
          this.discoveryPlatforms = append
            ? mergeDiscoveryItems(this.discoveryPlatforms, items, (item) => String(item.platformId))
            : items;
          this.discoveryPlatformsHasMore = Boolean(page.hasMore);
          this.discoveryPlatformsPageNo = Number(page.pageNo || 1);
          this.discoveryPlatformsPageSize = Number(page.pageSize || query.pageSize || 20);
          this.discoveryPlatformsTotal = Number(page.total || 0);
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "discoveryPlatforms", requestVersion)) {
          if (!append) {
            this.discoveryPlatforms = [];
            this.discoveryPlatformsHasMore = false;
          }
          this.discoveryError = errorMessage(error, "RSS 平台加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "discoveryPlatforms", requestVersion)) {
          this.discoveryLoading = false;
        }
      }
    },

    /** 按真实订阅人数分页查询跨平台热门 RSS 渠道。 */
    async loadPopularDiscoveryChannels(
      query: InspirationDiscoveryChannelQuery = {},
      options: DiscoveryLoadOptions = {}
    ) {
      const append = options.append === true;
      const requestVersion = nextRequestVersion(this, "discoveryChannels");
      this.discoveryLoading = true;
      this.discoveryError = "";
      try {
        const page = await listPopularInspirationDiscoveryChannels(query);
        if (isCurrentRequest(this, "discoveryChannels", requestVersion)) {
          const items = Array.isArray(page.items) ? page.items : [];
          this.discoveryChannels = append
            ? mergeDiscoveryItems(this.discoveryChannels, items, (item) => String(item.channelId))
            : items;
          this.discoveryChannelsHasMore = Boolean(page.hasMore);
          this.discoveryChannelsPlatformKey = "";
          this.discoveryChannelsPlatformName = "";
          this.discoveryChannelsPageNo = Number(page.pageNo || 1);
          this.discoveryChannelsPageSize = Number(page.pageSize || query.pageSize || 20);
          this.discoveryChannelsTotal = Number(page.total || 0);
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "discoveryChannels", requestVersion)) {
          if (!append) {
            this.discoveryChannels = [];
            this.discoveryChannelsHasMore = false;
            this.discoveryChannelsPlatformKey = "";
            this.discoveryChannelsPlatformName = "";
          }
          this.discoveryError = errorMessage(error, "热门 RSS 渠道加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "discoveryChannels", requestVersion)) {
          this.discoveryLoading = false;
        }
      }
    },

    /** 分页查询指定平台下的固定 RSS 和参数模板。 */
    async loadDiscoveryChannels(query: InspirationDiscoveryChannelQuery, options: DiscoveryLoadOptions = {}) {
      const append = options.append === true;
      const requestVersion = nextRequestVersion(this, "discoveryChannels");
      this.discoveryLoading = true;
      this.discoveryError = "";
      try {
        const page = await listInspirationDiscoveryChannels(query);
        if (isCurrentRequest(this, "discoveryChannels", requestVersion)) {
          const items = Array.isArray(page.items) ? page.items : [];
          this.discoveryChannels = append
            ? mergeDiscoveryItems(this.discoveryChannels, items, (item) => String(item.channelId))
            : items;
          this.discoveryChannelsHasMore = Boolean(page.hasMore);
          this.discoveryChannelsPlatformKey = String(page.platformKey || "");
          this.discoveryChannelsPlatformName = String(page.platformName || "");
          this.discoveryChannelsPageNo = Number(page.pageNo || 1);
          this.discoveryChannelsPageSize = Number(page.pageSize || query.pageSize || 20);
          this.discoveryChannelsTotal = Number(page.total || 0);
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "discoveryChannels", requestVersion)) {
          if (!append) {
            this.discoveryChannels = [];
            this.discoveryChannelsHasMore = false;
            this.discoveryChannelsPlatformKey = "";
            this.discoveryChannelsPlatformName = "";
          }
          this.discoveryError = errorMessage(error, "RSS 渠道加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "discoveryChannels", requestVersion)) {
          this.discoveryLoading = false;
        }
      }
    },

    /** 关注一个平台或渠道，并刷新共享菜单。 */
    async followTarget(
      targetType: "platform" | "channel",
      targetId: InspirationTargetId,
      followScene: "hotlist" | "subscription",
      inspirationType?: InspirationContentType | "hotlist"
    ) {
      const follow = await createInspirationFollow({
        followScene,
        targetType,
        targetId,
        inspirationType,
      });
      this.upsertFollow(follow);
      this.discoveryChannels = this.discoveryChannels.map((item) =>
        String(item.channelId) === String(targetId) ? { ...item, followed: true } : item
      );
      return follow;
    },

    /** 取消一个关注项。 */
    async cancelFollow(followId: InspirationTargetId) {
      await cancelInspirationFollow(followId);
      const removed = this.follows.find((item) => String(item.followId) === String(followId));
      this.follows = this.follows.filter((item) => String(item.followId) !== String(followId));
      if (removed?.channelId) {
        this.discoveryChannels = this.discoveryChannels.map((item) =>
          String(item.channelId) === String(removed.channelId) ? { ...item, followed: false } : item
        );
      }
    },

    /** 更新关注项置顶状态。 */
    async setFollowPinned(followId: InspirationTargetId, pinned: boolean) {
      const follow = await updateInspirationFollow({ followId, pinned });
      this.upsertFollow(follow);
    },

    /** 将现有 RSS 订阅移动到另一个用户灵感类型。 */
    async moveSubscription(followId: InspirationTargetId, inspirationType: InspirationContentType) {
      const follow = await updateInspirationFollow({ followId, inspirationType });
      this.upsertFollow(follow);
      return follow;
    },

    /** 创建自定义 RSS 并刷新菜单。 */
    async createCustomSubscription(payload: InspirationCustomSubscriptionInput) {
      const follow = await createCustomInspirationSubscription(payload);
      this.upsertFollow(follow);
      return follow;
    },

    /** 实例化系统 RSS 参数模板并刷新菜单。 */
    async createTemplateSubscription(payload: InspirationTemplateSubscriptionInput) {
      const follow = await createTemplateInspirationSubscription(payload);
      this.upsertFollow(follow);
      return follow;
    },

    /** 推进单频道已读游标并刷新未读数量。 */
    async markItemRead(channelId: InspirationTargetId, itemId: InspirationTargetId) {
      const follow = await readInspirationChannel(channelId, itemId);
      this.upsertFollow(follow);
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
      this.follows = await readAllInspirationChannels(channelId);
      this.timeline = this.timeline.map((item) =>
        channelId === undefined || String(item.channelId) === String(channelId) ? { ...item, unread: false } : item
      );
    },

    /** 返回指定类型的 active 订阅。 */
    subscriptionsByType(type: InspirationContentType | "") {
      return this.follows.filter(
        (item) => item.followScene === "subscription" && (!type || item.inspirationType === type)
      );
    },

    upsertFollow(follow: InspirationFollow) {
      const index = this.follows.findIndex((item) => String(item.followId) === String(follow.followId));
      if (index >= 0) {
        this.follows.splice(index, 1, follow);
      } else {
        this.follows.push(follow);
      }
      this.follows.sort((left, right) => {
        if (left.pinned !== right.pinned) return left.pinned ? -1 : 1;
        if (left.sortWeight !== right.sortWeight) return left.sortWeight - right.sortWeight;
        return String(left.followId).localeCompare(String(right.followId));
      });
    },
  },
});
