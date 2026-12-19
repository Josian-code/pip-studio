import type { LocationQuery, RouteLocationRaw } from "vue-router";
import { appendQuery } from "@/shared/lib/query";
import type {
  InspirationContentType,
  InspirationDiscoveryMode,
  InspirationRouteType,
  InspirationView,
} from "../api/subscription.api";

export const savedViews = { starred: "我的星标", later: "稍后阅读", notes: "我的笔记" } as const;
type SavedView = keyof typeof savedViews;

export interface InspirationRouteState {
  savedView?: SavedView | undefined;
  allChannels?: boolean | undefined;
  channelId?: string | undefined;
  discoverMode?: InspirationDiscoveryMode | undefined;
  itemId?: string | undefined;
  keyword?: string | undefined;
  originKeyword?: string | undefined;
  platformId?: string | undefined;
  subscriptionType?: InspirationContentType | undefined;
  subscriptionTypeKey?: string | undefined;
  type: InspirationRouteType;
  view: InspirationView;
}

const ROUTE_TYPES = new Set<InspirationRouteType>([
  "hotlist",
  "article",
  "social",
  "image",
  "audio",
  "video",
]);
const DISCOVERY_MODES = new Set<InspirationDiscoveryMode>([
  "category",
  "popular",
  "search",
  "platform",
]);
const CONTENT_TYPES = new Set<InspirationContentType>([
  "article",
  "social",
  "image",
  "audio",
  "video",
]);

/**
 * 将灵感页面 query 收敛为稳定的页面状态。
 */
export function normalizeInspirationRoute(
  query: LocationQuery | Record<string, unknown>,
  currentPath = ""
): InspirationRouteState {
  const rawType = String(query["type"] || "hotlist");
  const type = ROUTE_TYPES.has(rawType as InspirationRouteType)
    ? (rawType as InspirationRouteType)
    : "hotlist";
  const rawView = currentPath.startsWith("/ideas/discover")
    ? "discover"
    : String(query["view"] || "");
  let view: InspirationView;
  if (rawView === "discover") {
    view = "discover";
  } else if (type === "hotlist") {
    view = rawView === "subscription" ? "subscription" : "hotlist";
  } else {
    view = "subscription";
  }
  const platformId = String(query["platformId"] || "").trim() || undefined;
  const channelId = String(query["channelId"] || "").trim() || undefined;
  const itemId = String(query["itemId"] || "").trim() || undefined;
  const rawSubscriptionType = String(query["subscriptionType"] || "").trim();
  const subscriptionType = CONTENT_TYPES.has(rawSubscriptionType as InspirationContentType)
    ? (rawSubscriptionType as InspirationContentType)
    : undefined;
  if (view === "discover") {
    const rawMode = String(query["mode"] || "popular");
    const discoverMode = DISCOVERY_MODES.has(rawMode as InspirationDiscoveryMode)
      ? (rawMode as InspirationDiscoveryMode)
      : "popular";
    const subscriptionTypeKey = String(query["subscriptionTypeKey"] || "").trim() || undefined;
    const keyword = String(query["keyword"] || "").trim() || undefined;
    const originKeyword = String(query["originKeyword"] || "").trim() || undefined;
    const allChannels = String(query["allChannels"] || "").trim() === "true";
    return {
      type,
      view,
      channelId,
      discoverMode,
      keyword,
      platformId,
      subscriptionTypeKey,
      ...(allChannels ? { allChannels: true } : {}),
      ...(originKeyword ? { originKeyword } : {}),
    };
  }
  const savedView = String(query["savedView"] || "");
  if (view === "subscription" && Object.prototype.hasOwnProperty.call(savedViews, savedView)) {
    return { type: "hotlist", view, savedView: savedView as SavedView, itemId };
  }
  return {
    type,
    view,
    channelId,
    itemId,
    platformId,
    ...(subscriptionType ? { subscriptionType } : {}),
  };
}

/**
 * 构造灵感页面路由，避免 Shell 和工作区各自拼 query。
 */
export function inspirationPath(
  type: InspirationRouteType,
  view?: InspirationView,
  channelId?: string | number,
  itemId?: string | number,
  platformId?: string | number,
  subscriptionType?: InspirationContentType,
  savedView?: SavedView
): RouteLocationRaw {
  const query: Record<string, string> = { type };
  if (view && !(type === "hotlist" && view === "hotlist")) {
    query["view"] = view;
  }
  if (channelId !== undefined && channelId !== null && String(channelId).trim()) {
    query["channelId"] = String(channelId);
  }
  if (itemId !== undefined && itemId !== null && String(itemId).trim()) {
    query["itemId"] = String(itemId);
  }
  if (platformId !== undefined && platformId !== null && String(platformId).trim()) {
    query["platformId"] = String(platformId);
  }
  if (subscriptionType) {
    query["subscriptionType"] = subscriptionType;
  }
  if (savedView) query["savedView"] = savedView;
  return { path: "/ideas", query };
}

/**
 * 构造可刷新恢复的订阅发现页路由。
 */
export function inspirationDiscoverPath(
  type: InspirationRouteType,
  options: {
    allChannels?: boolean | undefined;
    keyword?: string | undefined;
    mode?: InspirationDiscoveryMode | undefined;
    originKeyword?: string | undefined;
    platformId?: string | number | undefined;
    subscriptionTypeKey?: string | undefined;
  } = {}
): RouteLocationRaw {
  const query: Record<string, string> = { type, mode: options.mode || "popular" };
  if (options.allChannels) {
    query["allChannels"] = "true";
  }
  if (String(options.originKeyword || "").trim()) {
    query["originKeyword"] = String(options.originKeyword).trim();
  }
  if (String(options.subscriptionTypeKey || "").trim()) {
    query["subscriptionTypeKey"] = String(options.subscriptionTypeKey).trim();
  }
  if (options.platformId !== undefined && String(options.platformId).trim()) {
    query["platformId"] = String(options.platformId);
  }
  if (String(options.keyword || "").trim()) {
    query["keyword"] = String(options.keyword).trim();
  }
  return { path: "/ideas/discover", query };
}

/**
 * 构造 Shell 二级菜单使用的字符串路由，统一热榜筛选和订阅频道参数。
 */
export function inspirationMenuPath(
  type: InspirationRouteType,
  options: {
    channelId?: string | number | undefined;
    platformId?: string | number | undefined;
    subscriptionType?: InspirationContentType | undefined;
    view?: InspirationView | undefined;
    savedView?: SavedView | undefined;
  } = {}
): string {
  const view = options.view;
  return appendQuery("/ideas", {
    type,
    ...(view && !(type === "hotlist" && view === "hotlist") ? { view } : {}),
    channelId: options.channelId,
    platformId: options.platformId,
    subscriptionType: options.subscriptionType,
    savedView: options.savedView,
  });
}

/**
 * 将页面类型映射为订阅内容类型。热榜下的订阅视图不限制内容类型。
 */
export function subscriptionTypeForRoute(type: InspirationRouteType): InspirationContentType | "" {
  return type === "hotlist" ? "" : type;
}

/**
 * 将订阅内容类型映射到前台灵感类型；文章归入“全部订阅”入口。
 */
export function routeTypeForSubscription(type: InspirationContentType): InspirationRouteType {
  return type;
}
