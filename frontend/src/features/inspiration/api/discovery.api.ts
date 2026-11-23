import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";
import type {
  InspirationContentType,
  InspirationSubscriptionOptions,
  InspirationCustomSubscriptionInput,
  InspirationCustomValidation,
  InspirationDiscoveryCategory,
  InspirationDiscoveryChannelPage,
  InspirationDiscoveryChannelQuery,
  InspirationDiscoveryPage,
  InspirationDiscoveryPlatform,
  InspirationDiscoveryPlatformQuery,
  InspirationFollow,
  InspirationHtmlSubscriptionInput,
  InspirationHtmlSubscriptionPreview,
  InspirationOpmlImportInput,
  InspirationOpmlImportResult,
  InspirationOpmlPreview,
  InspirationSourceRecognition,
  InspirationSubscriptionItem,
  InspirationTargetId,
  InspirationTemplateSubscriptionInput,
} from "./types";

const SOURCE_REQUEST_OPTIONS = { timeoutMs: 120_000 };

/** 查询新增 RSS 的当前功能开关和导入上限，不读取管理台私有配置。 */
export function getInspirationSubscriptionOptions() {
  return apiGet<InspirationSubscriptionOptions>("/inspiration/subscription/options");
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
export function previewInspirationDiscoveryChannel(channelId: InspirationTargetId, limit?: number) {
  return apiGet<InspirationSubscriptionItem[]>("/inspiration/subscription/discovery/channel/preview", {
    ...SOURCE_REQUEST_OPTIONS,
    query: { channelId, limit },
  });
}

/**
 * 校验公开 RSS/Atom 地址，不创建订阅。
 */
export function validateCustomInspirationSubscription(payload: InspirationCustomSubscriptionInput) {
  return apiPostJson<InspirationCustomValidation>(
    "/inspiration/subscription/custom/validate",
    payload,
    SOURCE_REQUEST_OPTIONS
  );
}

/**
 * 智能识别 Feed 地址或普通网站，未发现 Feed 时返回 HTML 转 RSS 建议。
 */
export function recognizeInspirationSubscriptionSource(payload: InspirationCustomSubscriptionInput) {
  return apiPostJson<InspirationSourceRecognition>(
    "/inspiration/subscription/source/recognize",
    payload,
    SOURCE_REQUEST_OPTIONS
  );
}

/**
 * 创建或复用公开无认证 RSS，并为当前 Workspace 自动关注。
 */
export function createCustomInspirationSubscription(payload: InspirationCustomSubscriptionInput) {
  return apiPostJson<InspirationFollow>("/inspiration/subscription/custom/create", payload, SOURCE_REQUEST_OPTIONS);
}

/**
 * 预览网页转 RSS 配方，selector 为空时由后端自动建议。
 */
export function previewHtmlInspirationSubscription(payload: InspirationHtmlSubscriptionInput) {
  return apiPostJson<InspirationHtmlSubscriptionPreview>(
    "/inspiration/subscription/html/preview",
    payload,
    SOURCE_REQUEST_OPTIONS
  );
}

/**
 * 创建 Workspace 私有网页转 RSS 频道。
 */
export function createHtmlInspirationSubscription(payload: InspirationHtmlSubscriptionInput) {
  return apiPostJson<InspirationFollow>("/inspiration/subscription/html/create", payload, SOURCE_REQUEST_OPTIONS);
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
  return apiPostJson<InspirationFollow>("/inspiration/subscription/template/create", payload, SOURCE_REQUEST_OPTIONS);
}

export function previewTemplateInspirationSubscription(payload: InspirationTemplateSubscriptionInput) {
  return apiPostJson<InspirationSourceRecognition>(
    "/inspiration/subscription/template/preview",
    payload,
    SOURCE_REQUEST_OPTIONS
  );
}
