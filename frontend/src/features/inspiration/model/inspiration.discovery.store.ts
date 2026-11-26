import { defineStore } from "pinia";

import {
  createCustomInspirationSubscription,
  createTemplateInspirationSubscription,
  listInspirationDiscoveryCategories,
  listInspirationDiscoveryChannels,
  listInspirationDiscoveryPlatforms,
  listPopularInspirationDiscoveryChannels,
  searchInspirationDiscoveryPlatforms,
} from "../api/discovery.api";
import type {
  InspirationCustomSubscriptionInput,
  InspirationDiscoveryCategory,
  InspirationDiscoveryChannel,
  InspirationDiscoveryChannelQuery,
  InspirationDiscoveryMode,
  InspirationDiscoveryPlatform,
  InspirationDiscoveryPlatformQuery,
  InspirationTargetId,
  InspirationTemplateSubscriptionInput,
} from "../api";
import { useInspirationFollowStore } from "./inspiration.follow.store";

type RequestScope = "categories" | "platforms" | "channels";

interface DiscoveryLoadOptions {
  append?: boolean | undefined;
}

interface InspirationDiscoveryState {
  categories: InspirationDiscoveryCategory[];
  channels: InspirationDiscoveryChannel[];
  channelsHasMore: boolean;
  channelsPlatformKey: string;
  channelsPlatformName: string;
  channelsPageNo: number;
  channelsPageSize: number;
  channelsTotal: number;
  error: string;
  loading: boolean;
  platforms: InspirationDiscoveryPlatform[];
  platformsCategoryKey: string;
  platformsHasMore: boolean;
  platformsPageNo: number;
  platformsPageSize: number;
  platformsTotal: number;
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
  (["categories", "platforms", "channels"] satisfies RequestScope[]).forEach((scope) => {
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

/** RSS 发现页的分类、平台和渠道目录状态。 */
export const useInspirationDiscoveryStore = defineStore("inspiration-discovery", {
  state: (): InspirationDiscoveryState => ({
    categories: [],
    channels: [],
    channelsHasMore: false,
    channelsPlatformKey: "",
    channelsPlatformName: "",
    channelsPageNo: 1,
    channelsPageSize: 20,
    channelsTotal: 0,
    error: "",
    loading: false,
    platforms: [],
    platformsCategoryKey: "",
    platformsHasMore: false,
    platformsPageNo: 1,
    platformsPageSize: 20,
    platformsTotal: 0,
    workspaceKey: "",
  }),
  actions: {
    /** 切换 Workspace 时清理发现目录和在途请求。 */
    activateWorkspace(workspaceKey: string) {
      if (workspaceKey === this.workspaceKey) return;
      invalidateRequests(this);
      this.$reset();
      this.workspaceKey = workspaceKey;
    },

    /** 查询 RSS 发现页的平台订阅类型。 */
    async loadCategories() {
      const requestVersion = nextRequestVersion(this, "categories");
      this.loading = true;
      this.error = "";
      try {
        const categories = await listInspirationDiscoveryCategories();
        if (isCurrentRequest(this, "categories", requestVersion)) {
          this.categories = Array.isArray(categories) ? categories : [];
        }
      } catch (error) {
        if (isCurrentRequest(this, "categories", requestVersion)) {
          this.categories = [];
          this.error = errorMessage(error, "订阅发现加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "categories", requestVersion)) {
          this.loading = false;
        }
      }
    },

    /** 按分类或搜索模式分页查询 RSS 平台。 */
    async loadPlatforms(
      mode: Extract<InspirationDiscoveryMode, "category" | "search">,
      query: InspirationDiscoveryPlatformQuery = {},
      options: DiscoveryLoadOptions = {}
    ) {
      const categoryKey = mode === "category" ? query.subscriptionTypeKey || "" : "";
      const append = options.append === true;
      const requestVersion = nextRequestVersion(this, "platforms");
      this.loading = true;
      this.error = "";
      try {
        const request = mode === "search" ? searchInspirationDiscoveryPlatforms : listInspirationDiscoveryPlatforms;
        const page = await request(query);
        if (isCurrentRequest(this, "platforms", requestVersion)) {
          const items = Array.isArray(page.items) ? page.items : [];
          this.platformsCategoryKey = categoryKey;
          this.platforms = append ? mergeItems(this.platforms, items, (item) => String(item.platformId)) : items;
          this.platformsHasMore = Boolean(page.hasMore);
          this.platformsPageNo = Number(page.pageNo || 1);
          this.platformsPageSize = Number(page.pageSize || query.pageSize || 20);
          this.platformsTotal = Number(page.total || 0);
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "platforms", requestVersion)) {
          if (!append) {
            this.platformsCategoryKey = categoryKey;
            this.platforms = [];
            this.platformsHasMore = false;
          }
          this.error = errorMessage(error, "RSS 平台加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "platforms", requestVersion)) {
          this.loading = false;
        }
      }
    },

    /** 按真实订阅人数分页查询跨平台热门 RSS 渠道。 */
    async loadPopularChannels(query: InspirationDiscoveryChannelQuery = {}, options: DiscoveryLoadOptions = {}) {
      const append = options.append === true;
      const requestVersion = nextRequestVersion(this, "channels");
      this.loading = true;
      this.error = "";
      try {
        const page = await listPopularInspirationDiscoveryChannels(query);
        if (isCurrentRequest(this, "channels", requestVersion)) {
          const items = Array.isArray(page.items) ? page.items : [];
          this.channels = append ? mergeItems(this.channels, items, (item) => String(item.channelId)) : items;
          this.channelsHasMore = Boolean(page.hasMore);
          this.channelsPlatformKey = "";
          this.channelsPlatformName = "";
          this.channelsPageNo = Number(page.pageNo || 1);
          this.channelsPageSize = Number(page.pageSize || query.pageSize || 20);
          this.channelsTotal = Number(page.total || 0);
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "channels", requestVersion)) {
          if (!append) {
            this.channels = [];
            this.channelsHasMore = false;
            this.channelsPlatformKey = "";
            this.channelsPlatformName = "";
          }
          this.error = errorMessage(error, "热门 RSS 渠道加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "channels", requestVersion)) {
          this.loading = false;
        }
      }
    },

    /** 分页查询指定平台下的固定 RSS 和参数模板。 */
    async loadChannels(query: InspirationDiscoveryChannelQuery, options: DiscoveryLoadOptions = {}) {
      const append = options.append === true;
      const requestVersion = nextRequestVersion(this, "channels");
      this.loading = true;
      this.error = "";
      try {
        const page = await listInspirationDiscoveryChannels(query);
        if (isCurrentRequest(this, "channels", requestVersion)) {
          const items = Array.isArray(page.items) ? page.items : [];
          this.channels = append ? mergeItems(this.channels, items, (item) => String(item.channelId)) : items;
          this.channelsHasMore = Boolean(page.hasMore);
          this.channelsPlatformKey = String(page.platformKey || "");
          this.channelsPlatformName = String(page.platformName || "");
          this.channelsPageNo = Number(page.pageNo || 1);
          this.channelsPageSize = Number(page.pageSize || query.pageSize || 20);
          this.channelsTotal = Number(page.total || 0);
        }
        return page;
      } catch (error) {
        if (isCurrentRequest(this, "channels", requestVersion)) {
          if (!append) {
            this.channels = [];
            this.channelsHasMore = false;
            this.channelsPlatformKey = "";
            this.channelsPlatformName = "";
          }
          this.error = errorMessage(error, "RSS 渠道加载失败");
        }
        throw error;
      } finally {
        if (isCurrentRequest(this, "channels", requestVersion)) {
          this.loading = false;
        }
      }
    },

    /** 创建自定义 RSS，并把新的关注关系同步到关注 Store。 */
    async createCustomSubscription(payload: InspirationCustomSubscriptionInput) {
      const follows = useInspirationFollowStore();
      const workspaceKey = follows.workspaceKey;
      const follow = await createCustomInspirationSubscription(payload);
      if (workspaceKey === follows.workspaceKey) follows.upsertFollow(follow);
      return follow;
    },

    /** 实例化系统 RSS 参数模板，并把新的关注关系同步到关注 Store。 */
    async createTemplateSubscription(payload: InspirationTemplateSubscriptionInput) {
      const follows = useInspirationFollowStore();
      const workspaceKey = follows.workspaceKey;
      const follow = await createTemplateInspirationSubscription(payload);
      if (workspaceKey === follows.workspaceKey) follows.upsertFollow(follow);
      return follow;
    },

    /** 更新发现目录中指定渠道的订阅状态。 */
    setChannelFollowed(channelId: InspirationTargetId, followed: boolean) {
      this.channels = this.channels.map((item) =>
        String(item.channelId) === String(channelId) ? { ...item, followed } : item
      );
    },
  },
});
