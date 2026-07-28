import { apiGet, apiPostJson, apiStreamForm } from "@/shared/api/request";
import type { StreamRequestOptions } from "@/shared/api/request";
import {
  toEditorSavePayload,
  type ArticleEditorPayload,
  type ArticleEditorSavePayload,
  type ArticlePreviewResult,
} from "@/features/content/editor";
import {
  normalizeHotspotItems,
  normalizeHotspotPagination,
  type HotspotItem,
  type HotspotPagination,
} from "@/features/inspiration/hotspot";

type ContentItemId = string | number;

interface WechatArticleApiRecord {
  [key: string]: unknown;
}

export interface ArticleNewContextPayload extends ArticleEditorPayload {
  hotspotChannels?: unknown[] | undefined;
  hotspotPagination?: HotspotPagination | undefined;
  hotspots?: HotspotItem[] | undefined;
  prefillHotspot?: string | null | undefined;
  prefillHotspotId?: string | number | null | undefined;
  prefillSourceType?: string | null | undefined;
}

interface ArticleDraftSavePayload extends ArticleEditorSavePayload {
  sourceType?: unknown | undefined;
  taskId?: unknown | undefined;
}

interface ArticleNewContextQuery {
  hotspot?: unknown | undefined;
  hotspotId?: unknown | undefined;
  sourceType?: unknown | undefined;
}

function normalizeArticleNewContextPayload(payload: ArticleNewContextPayload): ArticleNewContextPayload {
  const hotspots = normalizeHotspotItems(payload.hotspots);
  return {
    ...payload,
    hotspotChannels: payload.hotspotChannels,
    hotspotPagination: normalizeHotspotPagination(
      payload.hotspotPagination as WechatArticleApiRecord | null,
      hotspots.length
    ),
    hotspots,
  };
}

function toArticleDraftSavePayload(payload: ArticleDraftSavePayload) {
  const value = payload;
  return {
    ...toEditorSavePayload(value),
    sourceType: value.sourceType,
    taskId: value.taskId,
  };
}

/**
 * 查询新建文章工作台上下文。
 * @param query 来源类型和热点预填信息。
 * @returns 账号、热点、模板和默认配置，不改变后端业务状态。
 */
export function getArticleNewContext(query: ArticleNewContextQuery = {}) {
  return apiGet<ArticleNewContextPayload>("/content/item/newContext", {
    query: {
      hotspot: query.hotspot == null ? undefined : String(query.hotspot),
      hotspotId: query.hotspotId == null ? undefined : String(query.hotspotId),
      sourceType: query.sourceType == null ? undefined : String(query.sourceType),
    },
  }).then(normalizeArticleNewContextPayload);
}

/**
 * 保存文章草稿。
 * @param payload 文章标题、摘要、正文和模板信息。
 * @returns 保存后的编辑器载荷，会更新后端内容草稿事实。
 */
export function saveArticleDraft(payload: ArticleDraftSavePayload) {
  return apiPostJson<ArticleEditorPayload>("/content/item/saveDraft", toArticleDraftSavePayload(payload));
}

/**
 * 发起文章生成流式任务。
 * @param formData 账号、选题、模板和生成参数表单。
 * @param options 流式请求选项和事件回调。
 * @returns 流式读取控制结果，会触发后端文章生成过程。
 */
export function streamArticleGeneration(formData: FormData, options: StreamRequestOptions = {}) {
  return apiStreamForm("/content/item/generateStream", formData, options);
}

/**
 * 预览生成后的文章排版效果。
 * @param payload 文章标题、正文和模板信息。
 * @returns 预览 HTML 和元数据，不改变后端业务事实。
 */
export function previewGeneratedArticle(payload: ArticleEditorSavePayload) {
  return apiPostJson<ArticlePreviewResult>("/content/item/preview", toEditorSavePayload(payload));
}
