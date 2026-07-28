import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";
import type { RequestOptions } from "@/shared/api/request";
import type { HotspotPagination, StickerAccount, StickerDefaults, StickerHotspot } from "../types";

interface StickerPostApiRecord {
  [key: string]: unknown;
}

export interface StickerPostContextPayload extends StickerPostApiRecord {
  ok?: boolean | undefined;
  account?: StickerAccount | null | undefined;
  hotspotChannels?: StickerPostApiRecord[] | undefined;
  hotspotPagination: HotspotPagination;
  hotspots?: StickerHotspot[] | undefined;
  prefillHotspotId?: string | undefined;
  stickerDefaults: Partial<StickerDefaults>;
}

export interface StickerPostPlanResult extends StickerPostApiRecord {
  contentItemId?: string | number | null | undefined;
  ok?: boolean | undefined;
  plan?: StickerPostApiRecord | null | undefined;
}

export interface StickerPostImageResult extends StickerPostApiRecord {
  contentItemId?: string | number | null | undefined;
  mediaAssetId?: string | number | null | undefined;
  ok?: boolean | undefined;
  name?: string | undefined;
  url?: string | undefined;
}

export interface StickerPostCopyResult extends StickerPostApiRecord {
  ok?: boolean | undefined;
  caption?: unknown | undefined;
  textPrompt?: string | undefined;
  titleCandidates?: string[] | undefined;
  usedModel?: boolean | undefined;
}

export interface StickerPostPublishResult extends StickerPostApiRecord {
  contentItemId?: string | number | null | undefined;
  imageCount?: number | null | undefined;
  mediaId?: string | undefined;
  ok?: boolean | undefined;
  message?: string | undefined;
  publishPackageId?: string | number | null | undefined;
  taskId?: string | number | null | undefined;
}

export interface StickerPostPublishRequest extends StickerPostApiRecord {
  commandId?: string | number | null | undefined;
  content?: string | undefined;
  contentItemId?: string | number | null | undefined;
  images?: Array<{
    error?: string | undefined;
    message?: string | undefined;
    name?: string | undefined;
    path?: string | undefined;
    status?: string | undefined;
    url?: string | undefined;
  }>;
  sourceContentItemId?: string | number | null | undefined;
  title?: string | undefined;
}

export interface StickerPostPlanRequest {
  autoGenerateImages?: boolean | undefined;
  captionWords?: number | string | null | undefined;
  commandId?: string | number | null | undefined;
  contentItemId?: string | number | null | undefined;
  imageCount?: number | string | null | undefined;
  imageHeight?: number | string | null | undefined;
  imagePoints?: unknown | undefined;
  imageTitle?: unknown | undefined;
  imageWidth?: number | string | null | undefined;
  notes?: unknown | undefined;
  pendingPlan?: boolean | undefined;
  ratio?: string | undefined;
  sizeLabel?: string | undefined;
  sourceContentItemId?: string | number | null | undefined;
  sourceReference?: StickerPostApiRecord | null | undefined;
  sourceType?: string | undefined;
  sourceUrl?: unknown | undefined;
  uploadText?: unknown | undefined;
  uploadTitle?: unknown | undefined;
  uploadedImages?: unknown[] | undefined;
}

export interface StickerImageGenerateRequest {
  commandId?: string | number | null | undefined;
  contentItemId?: string | number | null | undefined;
  prompt: string;
  ratio?: string | undefined;
}

export interface StickerCopyRegenerateRequest {
  mode?: string | undefined;
  plan?: unknown | undefined;
}

function valueOf(source: StickerPostApiRecord | null | undefined, key: string): unknown {
  return source ? source[key] : undefined;
}

function firstPresent(...values: unknown[]): unknown {
  return values.find((value) => value !== undefined && value !== null && String(value).trim() !== "");
}

function normalizeRawStickerDefaults(value: StickerPostApiRecord | null | undefined): Partial<StickerDefaults> {
  return {
    imageCount: Number(firstPresent(valueOf(value, "imageCount"), 3)),
    ratio: String(firstPresent(valueOf(value, "ratio"), "")),
    imageWidth: Number(firstPresent(valueOf(value, "imageWidth"), 0)),
    imageHeight: Number(firstPresent(valueOf(value, "imageHeight"), 0)),
    sizeLabel: String(firstPresent(valueOf(value, "sizeLabel"), "")),
    captionWords: Number(firstPresent(valueOf(value, "captionWords"), 120)),
    notes: String(firstPresent(valueOf(value, "notes"), "")),
  };
}

/**
 * 归一化贴图创建上下文。
 * @param payload 后端返回的贴图上下文原始数据。
 * @returns 贴图创建页可直接消费的上下文，不改变后端业务状态。
 */
export function normalizeStickerPostContextPayload(
  payload: Partial<StickerPostContextPayload> = {}
): StickerPostContextPayload {
  const hotspots = Array.isArray(payload.hotspots) ? payload.hotspots : [];
  const rawHotspotPagination = payload.hotspotPagination || {};
  return {
    ok: payload.ok,
    account: payload.account || null,
    hotspotChannels: Array.isArray(payload.hotspotChannels) ? payload.hotspotChannels : [],
    hotspotPagination: {
      hasMore: Boolean(valueOf(rawHotspotPagination, "hasMore")),
      limit: Number(valueOf(rawHotspotPagination, "limit") || 0),
      nextOffset: Number(valueOf(rawHotspotPagination, "nextOffset") || 0),
      offset: Number(valueOf(rawHotspotPagination, "offset") || 0),
      total: Number(valueOf(rawHotspotPagination, "total") || hotspots.length),
    },
    hotspots,
    prefillHotspotId: String(payload.prefillHotspotId || ""),
    stickerDefaults: normalizeRawStickerDefaults(payload.stickerDefaults),
  };
}

/**
 * 查询贴图创建上下文。
 * @param params 可选热点标识，用于预填选题。
 * @returns 账号、热点和贴图默认配置，不改变后端业务状态。
 */
export function getStickerPostContext(params: { hotspotId?: unknown } = {}) {
  const hotspotId = params.hotspotId !== undefined && params.hotspotId !== null ? String(params.hotspotId).trim() : "";
  return apiGet<StickerPostContextPayload>("/content/sticker/context", {
    query: { hotspotId: hotspotId || undefined },
  }).then(normalizeStickerPostContextPayload);
}

/**
 * 生成贴图内容规划。
 * @param payload 选题、账号、尺寸和风格输入。
 * @param options 请求选项，可用于控制超时或静默策略。
 * @returns 贴图文案和图片规划，会触发后端内容规划动作。
 */
export function planStickerPost(payload: StickerPostPlanRequest, options: RequestOptions = {}) {
  return apiPostJson<StickerPostPlanResult>("/content/sticker/plan", payload, options);
}

/**
 * 上传贴图图片素材。
 * @param formData 图片文件表单。
 * @returns 上传后的图片素材信息，会写入后端素材事实。
 */
export function uploadStickerImage(formData: FormData) {
  return apiPostForm<StickerPostImageResult>("/material/asset/stickerUpload", formData);
}

/**
 * 生成贴图图片素材。
 * @param payload 图片提示词、尺寸和上下文。
 * @param options 请求选项，可用于控制超时或静默策略。
 * @returns 生成后的图片素材信息，会触发后端素材生成动作。
 */
export function generateStickerImage(payload: StickerImageGenerateRequest, options: RequestOptions = {}) {
  return apiPostJson<StickerPostImageResult>("/material/asset/stickerGenerate", payload, options);
}

/**
 * 重新生成贴图文案。
 * @param payload 当前贴图规划和重写要求。
 * @returns 新文案结果，会触发后端内容生成动作。
 */
export function regenerateStickerCopy(payload: StickerCopyRegenerateRequest) {
  return apiPostJson<StickerPostCopyResult>("/content/sticker/regenerateCopy", payload);
}

/**
 * 提交贴图发布包草稿。
 * @param payload 贴图内容、图片和目标平台信息。
 * @returns 发布包提交结果，会创建或推进后端发布事实。
 */
export function publishStickerPost(payload: StickerPostPublishRequest) {
  return apiPostJson<StickerPostPublishResult>("/publish/package/submitDraft", payload);
}
