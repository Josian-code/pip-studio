import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";

export type InspirationTargetId = string | number;
export type InspirationContentType = "article" | "social" | "image" | "audio" | "video";
export type InspirationRouteType = "hotlist" | InspirationContentType;
export type InspirationView = "hotlist" | "subscription" | "discover";
export type InspirationDiscoveryMode = "category" | "popular" | "search" | "platform";
export type InspirationContentStatus = "ready" | "fetching" | "unavailable";

/** 将历史或内部正文状态收敛为用户侧三态。 */
export function normalizeInspirationContentStatus(value: unknown): InspirationContentStatus {
  const status = String(value || "").trim().toLowerCase();
  if (status === "ready") return "ready";
  if (status === "fetching") return "fetching";
  return "unavailable";
}

export interface InspirationMedia {
  durationSeconds?: number | undefined;
  height?: number | undefined;
  mediaKey: string;
  mimeType?: string | undefined;
  pageUrl?: string | undefined;
  playbackAvailable: boolean;
  playbackExpiresAt?: string | undefined;
  playbackMode: "direct" | "embed" | "external" | string;
  playbackReason?: string | undefined;
  playbackUrl?: string | undefined;
  posterUrl?: string | undefined;
  provider?: string | undefined;
  providerMediaId?: string | undefined;
  sizeBytes?: number | undefined;
  source?: string | undefined;
  sourceUrl?: string | undefined;
  title?: string | undefined;
  type: "audio" | "file" | "image" | "video" | string;
  width?: number | undefined;
}

export interface InspirationSocialAuthor {
  avatarUrl?: string | undefined;
  handle?: string | undefined;
  name: string;
  verified?: boolean | undefined;
}

export interface InspirationSocialQuote {
  author?: InspirationSocialAuthor | undefined;
  body?: string | undefined;
  media: InspirationMedia[];
  sourcePostId?: string | undefined;
}

export interface InspirationSocialContext {
  author?: InspirationSocialAuthor | undefined;
  quotedPost?: InspirationSocialQuote | undefined;
  relationType: "original" | "quote" | "reply" | "repost" | string;
  replyToSourceId?: string | undefined;
  repostSourceId?: string | undefined;
  sourcePostId?: string | undefined;
  sourceThreadId?: string | undefined;
}

export interface InspirationFollow {
  channelId?: InspirationTargetId | undefined;
  customSource?: boolean | undefined;
  description?: string | undefined;
  followId: InspirationTargetId;
  followedTime?: string | undefined;
  followScene: "hotlist" | "subscription";
  iconSourceUrl?: string | undefined;
  iconStorageKey?: string | undefined;
  inspirationType: "hotlist" | InspirationContentType;
  key: string;
  name: string;
  pinned: boolean;
  platformId?: InspirationTargetId | undefined;
  platformKey?: string | undefined;
  platformLogoSourceUrl?: string | undefined;
  platformLogoStorageKey?: string | undefined;
  platformName?: string | undefined;
  sortWeight: number;
  sourceScope?: "system" | "workspace" | string | undefined;
  targetId: InspirationTargetId;
  targetType: "platform" | "channel";
  unreadCount: number;
}

export interface InspirationSubscriptionItem {
  author?: string | undefined;
  canonicalUrl?: string | undefined;
  channelId: InspirationTargetId;
  channelKey: string;
  channelName: string;
  contentLanguage?: string | undefined;
  coverSourceUrl?: string | undefined;
  coverStorageKey?: string | undefined;
  feedTime?: string | undefined;
  heatAvailable?: boolean | undefined;
  industryJson?: string | undefined;
  inspirationType: InspirationContentType;
  itemId: InspirationTargetId;
  lastSeenTime?: string | undefined;
  contentStatus?: InspirationContentStatus | undefined;
  hasMoreMedia?: boolean | undefined;
  mediaCount?: number | undefined;
  mediaPreview?: InspirationMedia[] | undefined;
  metricJson?: string | undefined;
  platformKey?: string | undefined;
  platformLogoSourceUrl?: string | undefined;
  platformLogoStorageKey?: string | undefined;
  platformName?: string | undefined;
  publishedTime?: string | undefined;
  publishedTimeReliable?: boolean | undefined;
  rawHeatText?: string | undefined;
  rawHeatValue?: number | undefined;
  sourceUrl?: string | undefined;
  sourceUpdatedTime?: string | undefined;
  summary?: string | undefined;
  title: string;
  unread?: boolean | undefined;
}

export interface InspirationSubscriptionPage {
  hasMore: boolean;
  items: InspirationSubscriptionItem[];
  nextCursorFeedTime?: string | undefined;
  nextCursorItemId?: InspirationTargetId | undefined;
}

export interface InspirationSubscriptionDetail extends InspirationSubscriptionItem {
  contentBody: string;
  contentFetchedTime?: string | undefined;
  contentFormat: "none" | "text" | "html" | "markdown";
  contentQuality?: number | undefined;
  contentSizeBytes: number;
  contentSource?: string | undefined;
  contentStatus: InspirationContentStatus;
  media: InspirationMedia[];
  socialContext?: InspirationSocialContext | undefined;
}

export interface InspirationImageMediaItem {
  author?: string | undefined;
  canonicalUrl?: string | undefined;
  channelId: InspirationTargetId;
  channelKey: string;
  channelName: string;
  feedTime?: string | undefined;
  itemId: InspirationTargetId;
  media: InspirationMedia;
  mediaPosition: number;
  platformKey?: string | undefined;
  platformLogoSourceUrl?: string | undefined;
  platformName?: string | undefined;
  publishedTime?: string | undefined;
  sameItemMediaCount: number;
  sourceUrl?: string | undefined;
  summary?: string | undefined;
  title: string;
  unread?: boolean | undefined;
}

export interface InspirationImageMediaPage {
  hasMore: boolean;
  items: InspirationImageMediaItem[];
  nextCursorFeedTime?: string | undefined;
  nextCursorItemId?: InspirationTargetId | undefined;
  nextCursorMediaKey?: string | undefined;
}

export interface InspirationContentFetchResult {
  contentStatus: InspirationContentStatus;
  existingContent: boolean;
  itemId: InspirationTargetId;
  jobId?: InspirationTargetId | undefined;
  retryAfterSeconds: number;
  reusedJob: boolean;
}

export interface InspirationContentStatusResult {
  contentFetchedTime?: string | undefined;
  contentQuality?: number | undefined;
  contentSource?: string | undefined;
  contentStatus: InspirationContentStatus;
  itemId: InspirationTargetId;
  jobId?: InspirationTargetId | undefined;
  retryAfterSeconds: number;
}

export interface InspirationDiscoveryCategory {
  key: string;
  label: string;
  platformCount: number;
}

export interface InspirationDiscoveryPlatform {
  channelCount: number;
  homeUrl?: string | undefined;
  logoSourceUrl?: string | undefined;
  logoStorageKey?: string | undefined;
  platformId: InspirationTargetId;
  platformKey: string;
  platformName: string;
  platformType: string;
  subscriberCount: number;
  subscriptionTypeKeys: string[];
}

export interface InspirationDiscoveryChannel {
  channelDescription?: string | undefined;
  channelId: InspirationTargetId;
  channelKey: string;
  channelName: string;
  entryType: string;
  followed: boolean;
  followable: boolean;
  homeUrl?: string | undefined;
  iconSourceUrl?: string | undefined;
  iconStorageKey?: string | undefined;
  logoSourceUrl?: string | undefined;
  logoStorageKey?: string | undefined;
  platformId: InspirationTargetId;
  platformKey: string;
  platformName: string;
  recommendedType?: InspirationContentType | undefined;
  recommendationReason?: string | undefined;
  subscriberCount: number;
  subscriptionAvailable: boolean;
  subscriptionStatus: "available" | "maintenance";
  templateDescription?: string | undefined;
  templateExample?: string | undefined;
  templateMaintainersJson?: string | undefined;
  templateProviderType?: string | undefined;
  templateRoute?: string | undefined;
  templateRuntimeRequirementsJson?: string | undefined;
  templateSchemaJson: string;
  templateVersion?: string | undefined;
}

export interface InspirationDiscoveryPage<T> {
  hasMore: boolean;
  items: T[];
  pageNo: number;
  pageSize: number;
  total: number;
}

export interface InspirationDiscoveryChannelPage extends InspirationDiscoveryPage<InspirationDiscoveryChannel> {
  platformId?: InspirationTargetId | undefined;
  platformKey: string;
  platformName: string;
}

export interface InspirationCustomValidation {
  message: string;
  normalizedUrl: string;
  sampleCount: number;
  suggestedName: string;
  valid: boolean;
}

export interface InspirationSourceSample {
  publishedAt?: string | undefined;
  title: string;
  url?: string | undefined;
}

export interface InspirationSourceRecognition {
  htmlDiscovered: boolean;
  message: string;
  normalizedUrl: string;
  sampleCount: number;
  samples: InspirationSourceSample[];
  status: "feed_ready" | "feed_discovered" | "template_matched" | "html_convertible" | "unsupported";
  suggestedName: string;
}

export interface InspirationHtmlSubscriptionInput {
  imageAttribute?: string | undefined;
  imageSelector?: string | undefined;
  inspirationType: InspirationContentType;
  itemSelector?: string | undefined;
  linkAttribute?: string | undefined;
  linkSelector?: string | undefined;
  name?: string | undefined;
  publishedTimeAttribute?: string | undefined;
  publishedTimeSelector?: string | undefined;
  summarySelector?: string | undefined;
  titleSelector?: string | undefined;
  url: string;
}

export interface InspirationHtmlSubscriptionPreview extends InspirationHtmlSubscriptionInput {
  normalizedUrl: string;
  sampleCount: number;
  samples: InspirationSourceSample[];
  suggestedName: string;
}

export interface InspirationOpmlPreviewItem {
  existingChannelId?: InspirationTargetId | undefined;
  feedUrl: string;
  folderPath?: string | undefined;
  homeUrl?: string | undefined;
  itemKey: string;
  status: "ready" | "existing" | "duplicate";
  title: string;
}

export interface InspirationOpmlPreview {
  duplicateCount: number;
  existingCount: number;
  expiresInSeconds: number;
  importableCount: number;
  items: InspirationOpmlPreviewItem[];
  previewToken: string;
  totalCount: number;
}

export interface InspirationOpmlImportResult {
  jobId?: InspirationTargetId | undefined;
  message: string;
  selectedCount: number;
  status: string;
  workspaceId?: InspirationTargetId | undefined;
}

export interface InspirationSubscriptionQuery {
  channelId?: InspirationTargetId | undefined;
  cursorFeedTime?: string | undefined;
  cursorItemId?: InspirationTargetId | undefined;
  inspirationType?: InspirationContentType | "" | undefined;
  keyword?: string | undefined;
  limit?: number | undefined;
  platformId?: InspirationTargetId | undefined;
}

export interface InspirationImageMediaQuery extends InspirationSubscriptionQuery {
  cursorMediaKey?: string | undefined;
}

export interface InspirationDiscoveryPlatformQuery {
  inspirationType?: InspirationContentType | undefined;
  keyword?: string | undefined;
  pageNo?: number | undefined;
  pageSize?: number | undefined;
  sort?: "hot" | "catalog" | undefined;
  subscriptionTypeKey?: string | undefined;
}

export interface InspirationDiscoveryChannelQuery {
  inspirationType?: InspirationContentType | undefined;
  keyword?: string | undefined;
  pageNo?: number | undefined;
  pageSize?: number | undefined;
  platformId?: InspirationTargetId | undefined;
  sort?: "hot" | "catalog" | undefined;
}

export interface InspirationCustomSubscriptionInput {
  inspirationType: InspirationContentType;
  name?: string | undefined;
  url: string;
}

export interface InspirationTemplateSubscriptionInput {
  inspirationType: InspirationContentType;
  parameters: Record<string, string>;
  templateChannelId: InspirationTargetId;
}

export interface InspirationOpmlImportInput {
  inspirationType: InspirationContentType;
  previewToken: string;
  selectedKeys: string[];
}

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
export function createInspirationFollow(payload: {
  followScene: "hotlist" | "subscription";
  inspirationType?: InspirationContentType | "hotlist" | undefined;
  targetId: InspirationTargetId;
  targetType: "platform" | "channel";
}) {
  return apiPostJson<InspirationFollow>("/inspiration/follow/create", payload);
}

/**
 * 更新关注项的置顶和排序。
 */
export function updateInspirationFollow(payload: {
  followId: InspirationTargetId;
  inspirationType?: InspirationContentType | undefined;
  pinned?: boolean | undefined;
  sortWeight?: number | undefined;
}) {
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
export function getInspirationSubscriptionDetail(itemId: InspirationTargetId) {
  return apiGet<InspirationSubscriptionDetail>("/inspiration/subscription/item/detail", {
    query: { itemId },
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
  return apiPostForm<InspirationContentFetchResult>("/inspiration/subscription/item/content/fetch", formData)
    .then((result) => ({
      ...result,
      contentStatus: normalizeInspirationContentStatus(result.contentStatus),
    }));
}

/**
 * 查询按需原文补齐状态。
 */
export function getInspirationSubscriptionContentStatus(itemId: InspirationTargetId) {
  return apiGet<InspirationContentStatusResult>("/inspiration/subscription/item/content/status", { query: { itemId } })
    .then((result) => ({
      ...result,
      contentStatus: normalizeInspirationContentStatus(result.contentStatus),
    }));
}

/**
 * 解析媒体当前播放能力。
 */
export function getInspirationMediaPlayback(itemId: InspirationTargetId, mediaKey: string) {
  return apiGet<InspirationMedia>("/inspiration/subscription/item/media/playback", {
    query: { itemId, mediaKey },
  });
}

/**
 * 查询 RSS 发现的平台订阅类型。
 */
export function listInspirationDiscoveryCategories() {
  return apiGet<InspirationDiscoveryCategory[]>("/inspiration/subscription/discovery/category");
}

/**
 * 按订阅类型分页查询 RSS 平台目录。
 */
export function listInspirationDiscoveryPlatforms(query: InspirationDiscoveryPlatformQuery = {}) {
  return apiGet<InspirationDiscoveryPage<InspirationDiscoveryPlatform>>(
    "/inspiration/subscription/discovery/platform",
    { query }
  );
}

/**
 * 按真实 Workspace 订阅数分页查询热门 RSS 渠道。
 */
export function listPopularInspirationDiscoveryChannels(query: InspirationDiscoveryChannelQuery = {}) {
  return apiGet<InspirationDiscoveryChannelPage>("/inspiration/subscription/discovery/popular", { query });
}

/**
 * 跨分类、跨灵感类型搜索全部 RSS 平台。
 */
export function searchInspirationDiscoveryPlatforms(query: InspirationDiscoveryPlatformQuery = {}) {
  return apiGet<InspirationDiscoveryPage<InspirationDiscoveryPlatform>>("/inspiration/subscription/discovery/search", {
    query,
  });
}

/**
 * 分页查询指定平台下可发现的固定 RSS 和参数模板。
 */
export function listInspirationDiscoveryChannels(query: InspirationDiscoveryChannelQuery) {
  return apiGet<InspirationDiscoveryChannelPage>("/inspiration/subscription/discovery/channel", { query });
}

/**
 * 查询公开 RSS 频道最近内容；无已采集样本时由后端执行临时预览抓取。
 */
export function previewInspirationDiscoveryChannel(channelId: InspirationTargetId, limit = 6) {
  return apiGet<InspirationSubscriptionItem[]>("/inspiration/subscription/discovery/channel/preview", {
    query: { channelId, limit },
  });
}

/**
 * 校验公开 RSS/Atom 地址，不创建订阅。
 */
export function validateCustomInspirationSubscription(payload: InspirationCustomSubscriptionInput) {
  return apiPostJson<InspirationCustomValidation>("/inspiration/subscription/custom/validate", payload);
}

/**
 * 智能识别 Feed 地址或普通网站，未发现 Feed 时返回 HTML 转 RSS 建议。
 */
export function recognizeInspirationSubscriptionSource(payload: InspirationCustomSubscriptionInput) {
  return apiPostJson<InspirationSourceRecognition>("/inspiration/subscription/source/recognize", payload);
}

/**
 * 创建或复用公开无认证 RSS，并为当前 Workspace 自动关注。
 */
export function createCustomInspirationSubscription(payload: InspirationCustomSubscriptionInput) {
  return apiPostJson<InspirationFollow>("/inspiration/subscription/custom/create", payload);
}

/**
 * 预览网页转 RSS 配方，selector 为空时由后端自动建议。
 */
export function previewHtmlInspirationSubscription(payload: InspirationHtmlSubscriptionInput) {
  return apiPostJson<InspirationHtmlSubscriptionPreview>("/inspiration/subscription/html/preview", payload);
}

/**
 * 创建 Workspace 私有网页转 RSS 频道。
 */
export function createHtmlInspirationSubscription(payload: InspirationHtmlSubscriptionInput) {
  return apiPostJson<InspirationFollow>("/inspiration/subscription/html/create", payload);
}

/**
 * 上传 OPML/XML 并返回本地去重后的安全预览。
 */
export function previewInspirationOpml(file: File) {
  const formData = new FormData();
  formData.append("file", file);
  return apiPostForm<InspirationOpmlPreview>("/inspiration/subscription/opml/preview", formData, {
    timeoutMs: 60_000,
  });
}

/**
 * 提交 OPML 异步导入，首次抓取由激活计划分批执行。
 */
export function importInspirationOpml(payload: InspirationOpmlImportInput) {
  return apiPostJson<InspirationOpmlImportResult>("/inspiration/subscription/opml/import", payload);
}

/**
 * 填写系统参数模板并创建或复用共享 RSS 实例。
 */
export function createTemplateInspirationSubscription(payload: InspirationTemplateSubscriptionInput) {
  return apiPostJson<InspirationFollow>("/inspiration/subscription/template/create", payload);
}
