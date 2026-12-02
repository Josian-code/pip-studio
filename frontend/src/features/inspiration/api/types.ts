export type InspirationTargetId = string | number;
export type InspirationContentType = "article" | "social" | "image" | "audio" | "video";
export type InspirationRouteType = "hotlist" | InspirationContentType;
export type InspirationView = "hotlist" | "subscription" | "discover";
export type InspirationDiscoveryMode = "category" | "popular" | "search" | "platform";
export type InspirationContentStatus = "ready" | "fetching" | "unavailable";

/** 将历史或内部正文状态收敛为用户侧三态。 */
export function normalizeInspirationContentStatus(value: unknown): InspirationContentStatus {
  const status = String(value || "")
    .trim()
    .toLowerCase();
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

export interface InspirationSubscriptionSettings {
  customTitle?: string | undefined;
  category?: string | undefined;
  isPrivate?: boolean | undefined;
  hideFromTimeline?: boolean | undefined;
}

export interface InspirationFollow extends InspirationSubscriptionSettings {
  sourceKind?: string | undefined;
  sourceUrl?: string | undefined;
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
  postLinks?: { text: string; href: string; parentPostText?: string | null }[];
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
  postLinks?: NonNullable<InspirationSubscriptionItem["postLinks"]>;
  summary?: string | undefined;
  author?: string | undefined;
  imageUrl?: string | undefined;
  media?: { type: string; sourceUrl: string; mimeType?: string; previewImageUrl?: string }[] | undefined;
  publishedAt?: string | undefined;
  title: string;
  url?: string | undefined;
}

export interface InspirationSourceRecognition {
  description?: string | undefined;
  homeUrl?: string | undefined;
  iconUrl?: string | undefined;
  recommendedType?: InspirationContentType | undefined;
  feedCandidates?: string[] | undefined;
  htmlDiscovered: boolean;
  message: string;
  normalizedUrl: string;
  sampleCount: number;
  samples: InspirationSourceSample[];
  status: "feed_ready" | "feed_pending" | "feed_discovered" | "template_matched" | "html_convertible" | "unsupported";
  suggestedName: string;
}

export interface InspirationHtmlSubscriptionInput extends InspirationSubscriptionSettings {
  titleAttribute?: string | undefined;
  summaryAttribute?: string | undefined;
  contentSelector?: string | undefined;
  encoding?: string | undefined;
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
  feedUrl: string;
  normalizedUrl: string;
  sampleCount: number;
  samples: InspirationSourceSample[];
  suggestedName: string;
}

export interface InspirationOpmlPreviewItem {
  inspirationType?: InspirationContentType | undefined;
  existingChannelId?: InspirationTargetId | undefined;
  feedUrl: string;
  folderPath?: string | undefined;
  homeUrl?: string | undefined;
  itemKey: string;
  status: "ready" | "existing" | "duplicate" | "invalid" | "blocked";
  reason?: string | undefined;
  title: string;
}

export interface InspirationOpmlPreview {
  invalidCount?: number | undefined;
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
  subscriptionTypeKey?: string | undefined;
  inspirationType?: InspirationContentType | undefined;
  keyword?: string | undefined;
  pageNo?: number | undefined;
  pageSize?: number | undefined;
  platformId?: InspirationTargetId | undefined;
  sort?: "hot" | "catalog" | undefined;
}

export interface InspirationCustomSubscriptionInput extends InspirationSubscriptionSettings {
  inspirationType: InspirationContentType;
  name?: string | undefined;
  url: string;
}

export interface InspirationTemplateSubscriptionInput extends InspirationSubscriptionSettings {
  inspirationType: InspirationContentType;
  parameters: Record<string, string>;
  templateChannelId: InspirationTargetId;
}

export interface InspirationOpmlImportInput {
  typeOverrides?: Record<string, InspirationContentType> | undefined;
  inspirationType: InspirationContentType;
  previewToken: string;
  selectedKeys: string[];
}
/** 新增来源流程只消费与用户操作相关的公开系统配置。 */
export interface InspirationSubscriptionOptions {
  sourceCreationEnabled: boolean;
  opmlImportEnabled: boolean;
  htmlToRssEnabled: boolean;
  opmlMaxFeeds: number;
}
