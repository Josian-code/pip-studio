import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";
import { buildApiUrl } from "@/shared/api/url";
import { normalizeInspirationContentStatus } from "./types";
import type {
  InspirationContentFetchResult,
  InspirationContentStatusResult,
  InspirationContentType,
  InspirationFollow,
  InspirationImageMediaPage,
  InspirationImageMediaQuery,
  InspirationMedia,
  InspirationSubscriptionDetail,
  InspirationSubscriptionItem,
  InspirationSubscriptionPage,
  InspirationSubscriptionQuery,
  InspirationTargetId,
  InspirationSubscriptionSettings,
} from "./types";

export type {
  InspirationContentFetchResult,
  InspirationContentStatus,
  InspirationContentStatusResult,
  InspirationContentType,
  InspirationCustomSubscriptionInput,
  InspirationCustomValidation,
  InspirationDiscoveryCategory,
  InspirationDiscoveryChannel,
  InspirationDiscoveryChannelPage,
  InspirationDiscoveryChannelQuery,
  InspirationDiscoveryMode,
  InspirationDiscoveryPage,
  InspirationDiscoveryPlatform,
  InspirationDiscoveryPlatformQuery,
  InspirationFollow,
  InspirationHtmlSubscriptionInput,
  InspirationHtmlSubscriptionPreview,
  InspirationImageMediaItem,
  InspirationImageMediaPage,
  InspirationImageMediaQuery,
  InspirationMedia,
  InspirationOpmlImportInput,
  InspirationOpmlImportResult,
  InspirationOpmlPreview,
  InspirationOpmlPreviewItem,
  InspirationRouteType,
  InspirationSocialAuthor,
  InspirationSocialContext,
  InspirationSocialQuote,
  InspirationSourceRecognition,
  InspirationSourceSample,
  InspirationSubscriptionDetail,
  InspirationSubscriptionItem,
  InspirationSubscriptionPage,
  InspirationSubscriptionQuery,
  InspirationTargetId,
  InspirationTemplateSubscriptionInput,
  InspirationView,
} from "./types";

/**
 * 查询当前用户的热榜关注和 RSS 订阅菜单。
 */
export function listInspirationFollows(
  query: {
    followScene?: "hotlist" | "subscription" | undefined;
    inspirationType?: InspirationContentType | undefined;
  } = {}
) {
  return apiGet<InspirationFollow[]>("/inspiration/follow/list", { query });
}

/**
 * 创建或重新激活平台、热榜渠道或订阅频道关注。
 */
export function createInspirationFollow(
  payload: InspirationSubscriptionSettings & {
    followScene: "hotlist" | "subscription";
    inspirationType?: InspirationContentType | "hotlist" | undefined;
    targetId: InspirationTargetId;
    targetType: "platform" | "channel";
  }
) {
  return apiPostJson<InspirationFollow>("/inspiration/follow/create", payload);
}

/**
 * 更新关注项的置顶和排序。
 */
export function updateInspirationFollow(
  payload: InspirationSubscriptionSettings & {
    followId: InspirationTargetId;
    inspirationType?: InspirationContentType | undefined;
    pinned?: boolean | undefined;
    sortWeight?: number | undefined;
  }
) {
  return apiPostJson<InspirationFollow>("/inspiration/follow/update", payload);
}

/**
 * 取消关注，不删除渠道和历史内容。
 */
export function cancelInspirationFollow(followId: InspirationTargetId) {
  return apiPostJson<InspirationFollow>("/inspiration/follow/cancel", { followId });
}

/**
 * 推进单个订阅频道的已读游标。
 */
export function readInspirationChannel(channelId: InspirationTargetId, channelItemId: InspirationTargetId) {
  return apiPostJson<InspirationFollow>("/inspiration/follow/read", { channelId, channelItemId });
}

/**
 * 将单个频道或全部订阅按最新稳定游标标记为已读。
 */
export function readAllInspirationChannels(channelId?: InspirationTargetId) {
  return apiPostJson<InspirationFollow[]>("/inspiration/follow/read-all", channelId === undefined ? {} : { channelId });
}

/**
 * 查询当前用户已订阅频道的混合时间流。
 */
export function listInspirationSubscriptions(query: InspirationSubscriptionQuery = {}) {
  return apiGet<InspirationSubscriptionPage>("/inspiration/subscription/list", { query });
}

/**
 * 按媒体单元查询图片订阅时间流。
 */
export function listInspirationImageMedia(query: InspirationImageMediaQuery = {}) {
  return apiGet<InspirationImageMediaPage>("/inspiration/subscription/image/list", { query });
}

/**
 * 按条目 ID 单独加载订阅正文详情，避免列表请求携带大正文。
 */
export function getInspirationSubscriptionDetail(itemId: InspirationTargetId, signal?: AbortSignal) {
  return apiGet<InspirationSubscriptionDetail>("/inspiration/subscription/item/detail", {
    query: { itemId },
    signal,
  }).then((detail) => ({
    ...detail,
    contentStatus: normalizeInspirationContentStatus(detail.contentStatus),
  }));
}

/**
 * 提交按需原文补齐任务。
 */
export function fetchInspirationSubscriptionContent(itemId: InspirationTargetId) {
  const formData = new FormData();
  formData.append("itemId", String(itemId));
  return apiPostForm<InspirationContentFetchResult>("/inspiration/subscription/item/content/fetch", formData).then(
    (result) => ({
      ...result,
      contentStatus: normalizeInspirationContentStatus(result.contentStatus),
    })
  );
}

/**
 * 查询按需原文补齐状态。
 */
export function getInspirationSubscriptionContentStatus(itemId: InspirationTargetId) {
  return apiGet<InspirationContentStatusResult>("/inspiration/subscription/item/content/status", {
    query: { itemId },
  }).then((result) => ({
    ...result,
    contentStatus: normalizeInspirationContentStatus(result.contentStatus),
  }));
}

/**
 * 解析媒体当前播放能力。
 */
export function getInspirationMediaPlayback(itemId: InspirationTargetId, mediaKey: string, signal?: AbortSignal) {
  return apiGet<InspirationMedia>("/inspiration/subscription/item/media/playback", {
    query: { itemId, mediaKey },
    signal,
  }).then((media) => ({
    ...media,
    playbackUrl: media.playbackUrl?.startsWith("/inspiration/") ? buildApiUrl(media.playbackUrl) : media.playbackUrl,
  }));
}

/** X 直链通过受控中转播放；这里只选择请求路径，授权与地址白名单仍由后端检查。 */
export function requiresInspirationMediaStream(media: InspirationMedia): boolean {
  if (media.type !== "video" || media.playbackMode !== "direct") return false;
  try {
    const url = new URL(media.sourceUrl || "");
    return url.protocol === "https:" && url.hostname === "video.twimg.com" && url.pathname.toLowerCase().endsWith(".mp4");
  } catch {
    return false;
  }
}
