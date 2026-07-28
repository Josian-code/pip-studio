import { apiGet, apiPostJson } from "@/shared/api/request";
import type { RequestOptions } from "@/shared/api/request";
import type { AigcQualityPayload } from "../../detection";

interface AigcReductionApiRecord {
  [key: string]: unknown;
}
type ArticleId = string | number;

interface RawReducibleDraftItem extends AigcReductionApiRecord {
  id?: ArticleId | undefined;
  composite_score?: unknown | undefined;
  quality_humanizer_labels?: string[] | undefined;
  quality_humanizer_summary?: string | undefined;
  quality_label?: string | undefined;
  source_type_label?: string | undefined;
  status?: string | undefined;
  status_label?: string | undefined;
  summary?: string | undefined;
  title?: string | undefined;
  updated_at?: string | undefined;
}

export interface ReducibleDraftItem extends AigcReductionApiRecord {
  id?: ArticleId | undefined;
  compositeScore?: unknown | undefined;
  qualityHumanizerLabels?: string[] | undefined;
  qualityHumanizerSummary?: string | undefined;
  qualityLabel?: string | undefined;
  sourceTypeLabel?: string | undefined;
  status?: string | undefined;
  statusLabel?: string | undefined;
  summary?: string | undefined;
  title?: string | undefined;
  updatedAt?: string | undefined;
}

interface RawReducibleDraftsPayload extends AigcReductionApiRecord {
  ok?: boolean | undefined;
  draft_quota?: {
    used?: number | undefined;
  } & AigcReductionApiRecord;
  drafts?: RawReducibleDraftItem[] | undefined;
}

export interface ReducibleDraftsPayload extends AigcReductionApiRecord {
  ok?: boolean | undefined;
  draftQuota?:
    | ({
        used?: number | undefined;
      } & AigcReductionApiRecord)
    | undefined;
  drafts?: ReducibleDraftItem[] | undefined;
}

export interface AigcRewritePayload extends AigcReductionApiRecord {
  aiTasteMode?: string | undefined;
  commandId?: string | number | undefined;
  reduceAiTier?: string | undefined;
  report?: string | undefined;
  source?: string | undefined;
  strength?: string | undefined;
  target?: string | undefined;
  thirdPartyReport?: string | undefined;
}

export interface AigcRewriteDetail extends AigcReductionApiRecord {
  rewrittenCount?: unknown | undefined;
  totalCount?: unknown | undefined;
}

export interface AigcRewriteReview extends AigcReductionApiRecord {
  changeRatio?: unknown | undefined;
  fastRewrite?: AigcRewriteDetail | null | undefined;
  message?: string | undefined;
  noRewriteNeeded?: unknown | undefined;
  partialRewrite?: unknown | undefined;
  partialRewriteDetail?: AigcRewriteDetail | null | undefined;
  reduceAiTierLabel?: string | undefined;
  standardRewrite?: AigcRewriteDetail | false | null | undefined;
  weakRewrite?: unknown | undefined;
}

export interface AigcRewriteArticle extends AigcReductionApiRecord {
  contentPlan?: unknown | undefined;
  htmlContent?: string | null | undefined;
  id?: ArticleId | undefined;
  lastTaskId?: ArticleId | null | undefined;
  markdownContent?: string | null | undefined;
  quality?: AigcQualityPayload | null | undefined;
  sourcePayload?: AigcReductionApiRecord | null | undefined;
  sourceType?: string | null | undefined;
  sourceTypeLabel?: string | null | undefined;
  status?: string | undefined;
  statusLabel?: string | null | undefined;
  summary?: string | null | undefined;
  themeName?: string | null | undefined;
  title?: string | undefined;
  updatedAt?: string | null | undefined;
}

export interface AigcRewriteAccount extends AigcReductionApiRecord {
  defaultTheme?: string | null | undefined;
  defaultThemeLabel?: string | null | undefined;
  id?: ArticleId | null | undefined;
  name?: string | null | undefined;
}

export interface AigcRewriteArticleTask extends AigcReductionApiRecord {
  displayType?: string | null | undefined;
  id?: ArticleId | null | undefined;
  output?: AigcReductionApiRecord | null | undefined;
  status?: string | null | undefined;
  statusLabel?: string | null | undefined;
  type?: string | null | undefined;
}

export interface AigcRewriteResult extends AigcReductionApiRecord {
  account?: AigcRewriteAccount | null | undefined;
  ok?: boolean | undefined;
  article?: AigcRewriteArticle | null | undefined;
  articleTasks?: AigcRewriteArticleTask[] | undefined;
  draftReview?: AigcRewriteReview | null | undefined;
  learnedTemplates?: AigcReductionApiRecord[] | undefined;
  message?: string | undefined;
  needsFinalQualityCheck?: boolean | undefined;
  previewDoc?: string | null | undefined;
  quality?: AigcQualityPayload | null | undefined;
  qualityRefreshPending?: boolean | undefined;
  review?: AigcRewriteReview | null | undefined;
  systemTemplates?: AigcReductionApiRecord[] | undefined;
}

function normalizeDraftItem(item: RawReducibleDraftItem): ReducibleDraftItem {
  const {
    composite_score: _compositeScore,
    quality_humanizer_labels: _qualityHumanizerLabels,
    quality_humanizer_summary: _qualityHumanizerSummary,
    quality_label: _qualityLabel,
    source_type_label: _sourceTypeLabel,
    status_label: _statusLabel,
    updated_at: _updatedAt,
    ...rest
  } = item;
  return {
    ...rest,
    compositeScore: item.composite_score,
    qualityHumanizerLabels: item.quality_humanizer_labels,
    qualityHumanizerSummary: item.quality_humanizer_summary,
    qualityLabel: item.quality_label,
    sourceTypeLabel: item.source_type_label,
    statusLabel: item.status_label,
    updatedAt: item.updated_at,
  };
}

/**
 * 归一化可降 AI 草稿列表。
 * @param payload 后端草稿列表原始响应。
 * @returns 前端草稿列表结构，不改变后端业务状态。
 */
export function normalizeDraftsPayload(payload: RawReducibleDraftsPayload): ReducibleDraftsPayload {
  const { draft_quota: _draftQuota, ...rest } = payload;
  return {
    ...rest,
    draftQuota: payload.draft_quota,
    drafts: (payload.drafts || []).map(normalizeDraftItem),
  };
}

/**
 * 查询可进行降 AI 处理的草稿。
 * @returns 可处理草稿和额度信息，不改变后端业务状态。
 */
export function getReducibleDrafts() {
  return apiGet<RawReducibleDraftsPayload>("/content/item/drafts").then(normalizeDraftsPayload);
}

/**
 * 对指定文章执行降 AI 改写。
 * @param articleId 内容作品标识。
 * @param payload 改写强度、说明和上下文。
 * @param options 请求选项，可用于控制超时或静默策略。
 * @returns 改写结果，会触发后端内容处理动作。
 */
export function reduceArticleAi(articleId: ArticleId, payload: AigcRewritePayload, options: RequestOptions = {}) {
  return apiPostJson<AigcRewriteResult>("/content/item/reduceAi", payload, {
    ...options,
    query: { ...options.query, contentItemId: articleId },
  });
}

/**
 * 对指定文章执行拟人化改写。
 * @param articleId 内容作品标识。
 * @param payload 改写强度、说明和上下文。
 * @param options 请求选项，可用于控制超时或静默策略。
 * @returns 拟人化处理结果，会触发后端内容处理动作。
 */
export function humanizeArticle(articleId: ArticleId, payload: AigcRewritePayload, options: RequestOptions = {}) {
  return apiPostJson<AigcRewriteResult>("/content/item/humanize", payload, {
    ...options,
    query: { ...options.query, contentItemId: articleId },
  });
}
