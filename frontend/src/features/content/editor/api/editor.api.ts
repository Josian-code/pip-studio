import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";
import type { AigcQualityPayload } from "@/features/content/aigc";

type ContentItemId = string | number | null | undefined | { value?: string | number | null | undefined };

interface ArticleEditorApiRecord {
  [key: string]: unknown;
}

export interface ArticleEditorAccount extends ArticleEditorApiRecord {
  defaultTheme?: string | null | undefined;
  defaultThemeLabel?: string | null | undefined;
  id?: string | number | null | undefined;
  name?: string | null | undefined;
}

export interface ArticleTemplateMeta extends ArticleEditorApiRecord {
  themeColors?: Record<string, unknown> | undefined;
}

export interface ArticleTemplateSource extends ArticleEditorApiRecord {
  category?: string | null | undefined;
  label?: string | null | undefined;
  meta?: ArticleTemplateMeta | null | undefined;
  name?: string | null | undefined;
  previewKey?: string | null | undefined;
  previewKind?: string | null | undefined;
}

export interface ArticleSourcePayload extends ArticleEditorApiRecord {
  contentFormat?: string | null | undefined;
  contentPlan?: unknown | undefined;
  followEnabled?: unknown | undefined;
  followText?: string | null | undefined;
  riskMode?: unknown | undefined;
  riskText?: string | null | undefined;
  runQualityCheck?: unknown | undefined;
  templateKey?: string | null | undefined;
  templateKind?: string | null | undefined;
  templateLabel?: string | null | undefined;
  templateName?: string | null | undefined;
  templateScope?: string | null | undefined;
  themeName?: string | null | undefined;
  wordCountRange?: string | null | undefined;
}

export interface ArticleApiArticle extends ArticleEditorApiRecord {
  contentItemId?: string | number | null | undefined;
  contentPlan?: unknown | undefined;
  coverImagePath?: string | null | undefined;
  htmlContent?: string | null | undefined;
  id?: string | number | null | undefined;
  lastTaskId?: string | number | null | undefined;
  markdownContent?: string | null | undefined;
  quality?: AigcQualityPayload | null | undefined;
  sourcePayload?: ArticleSourcePayload | null | undefined;
  sourceType?: string | null | undefined;
  sourceTypeLabel?: string | null | undefined;
  status?: string | null | undefined;
  statusLabel?: string | null | undefined;
  summary?: string | null | undefined;
  themeName?: string | null | undefined;
  title?: string | null | undefined;
  updatedAt?: string | null | undefined;
}

export interface ArticleEditorSession extends ArticleEditorApiRecord {
  accounts?: ArticleEditorAccount[] | undefined;
}

export interface ArticleEditorVersion extends ArticleEditorApiRecord {
  createdAt?: string | null | undefined;
  id?: string | number | null | undefined;
  versionNo?: string | number | null | undefined;
}

export interface ArticleInlineImages extends ArticleEditorApiRecord {
  taskId?: string | number | null | undefined;
}

export interface ArticleEditorTaskOutput extends ArticleEditorApiRecord {
  inlineImages?: ArticleInlineImages | null | undefined;
}

export interface ArticleEditorTask extends ArticleEditorApiRecord {
  displayType?: string | null | undefined;
  id?: string | number | null | undefined;
  output?: ArticleEditorTaskOutput | null | undefined;
  status?: string | null | undefined;
  statusLabel?: string | null | undefined;
  type?: string | null | undefined;
}

export interface ArticleEditorPayload extends ArticleEditorApiRecord {
  account?: ArticleEditorAccount | null | undefined;
  accounts?: ArticleEditorAccount[] | undefined;
  article?: ArticleApiArticle | null | undefined;
  articleTasks?: ArticleEditorTask[] | undefined;
  draftQuota?: unknown | undefined;
  hotspotChannels?: unknown[] | undefined;
  hotspotPagination?: unknown | undefined;
  hotspots?: unknown[] | undefined;
  learnedTemplates?: ArticleTemplateSource[] | undefined;
  message?: string | undefined;
  ok?: boolean | undefined;
  prefillHotspot?: string | null | undefined;
  prefillHotspotId?: string | number | null | undefined;
  prefillSourceType?: string | null | undefined;
  previewDoc?: string | null | undefined;
  session?: ArticleEditorSession | null | undefined;
  styles?: unknown[] | undefined;
  systemTemplates?: ArticleTemplateSource[] | undefined;
  themes?: unknown[] | undefined;
  versions?: ArticleEditorVersion[] | undefined;
}

export interface ArticlePreviewResult extends ArticleEditorApiRecord {
  message?: string | undefined;
  ok?: boolean | undefined;
  previewDoc?: string | null | undefined;
  summary?: string | null | undefined;
}

export interface ArticleAssistResult extends ArticleEditorApiRecord {
  generatedText?: string | null | undefined;
  message?: string | null | undefined;
  ok?: boolean | undefined;
}

export interface ArticleImageResult extends ArticleEditorApiRecord {
  message?: string | null | undefined;
  name?: string | null | undefined;
  ok?: boolean | undefined;
  url?: string | null | undefined;
}

export interface ArticleEditorSavePayload {
  contentFormat?: string | undefined;
  htmlContent?: unknown | undefined;
  markdownContent?: unknown | undefined;
  sourceType?: unknown | undefined;
  summary?: string | undefined;
  taskId?: unknown | undefined;
  templateKey?: string | undefined;
  templateKind?: string | undefined;
  templateLabel?: string | undefined;
  templateScope?: string | undefined;
  themeName?: string | undefined;
  title?: string | undefined;
}

export interface ArticleAssistPayload {
  contentFormat?: string | undefined;
  contextAfter?: unknown | undefined;
  contextBefore?: unknown | undefined;
  instruction?: unknown | undefined;
  markdownContent?: unknown | undefined;
  operation?: unknown | undefined;
  selectedText?: unknown | undefined;
}

export interface ArticleGenerateImagePayload {
  promptHint?: unknown | undefined;
}

/**
 * 将编辑器输入归一化为保存载荷。
 * @param payload 编辑器表单或运行时快照。
 * @returns 后端保存接口需要的文章载荷，不改变后端业务状态。
 */
export function toEditorSavePayload(payload: Partial<ArticleEditorSavePayload> = {}): ArticleEditorSavePayload {
  const value = (payload || {}) as ArticleEditorSavePayload;
  return {
    title: value.title || "未命名文章",
    summary: value.summary || "",
    contentFormat: value.contentFormat || "html",
    themeName: value.themeName || "professional-clean",
    templateScope: value.templateScope || "system",
    templateKind: value.templateKind || "system_theme",
    templateKey: value.templateKey || value.themeName || "professional-clean",
    templateLabel: value.templateLabel || "",
    markdownContent: value.markdownContent || "",
    htmlContent: value.htmlContent || "",
  };
}

/**
 * 查询文章编辑器载荷。
 * @param contentItemId 内容作品标识。
 * @returns 文章正文、模板、版本和任务上下文，不改变后端业务状态。
 */
export function getArticleEditorPayload(contentItemId: ContentItemId) {
  return apiGet<ArticleEditorPayload>("/content/item/editor", { query: { contentItemId: String(contentItemId) } });
}

/**
 * 预览文章排版效果。
 * @param payload 文章标题、正文和模板信息。
 * @returns 预览 HTML 和元数据，不改变后端业务事实。
 */
export function previewArticle(payload: ArticleEditorSavePayload) {
  return apiPostJson<ArticlePreviewResult>("/content/item/preview", toEditorSavePayload(payload));
}

/**
 * 保存已有文章编辑结果。
 * @param contentItemId 内容作品标识。
 * @param payload 编辑后的标题、摘要、正文和模板信息。
 * @returns 保存后的编辑器载荷，会更新后端内容草稿事实。
 */
export function saveArticleEdit(contentItemId: ContentItemId, payload: ArticleEditorSavePayload) {
  return apiPostJson<ArticleEditorPayload>("/content/item/saveDraft", {
    ...toEditorSavePayload(payload),
    contentItemId,
  });
}

/**
 * 调用 AI 辅助编辑文章片段。
 * @param contentItemId 内容作品标识。
 * @param payload 选中文本、上下文和编辑指令。
 * @returns AI 辅助编辑结果，会触发后端内容辅助动作。
 */
export function assistArticleContent(contentItemId: ContentItemId, payload: ArticleAssistPayload) {
  return apiPostJson<ArticleAssistResult>("/content/item/assist", payload, {
    query: { contentItemId: String(contentItemId) },
  });
}

/**
 * 上传文章配图素材。
 * @param contentItemId 内容作品标识。
 * @param formData 图片文件表单。
 * @returns 上传后的图片信息，会写入后端素材事实。
 */
export function uploadArticleImage(contentItemId: ContentItemId, formData: FormData) {
  return apiPostForm<ArticleImageResult>("/material/articleImage/upload", formData, {
    query: { contentItemId: String(contentItemId) },
  });
}

/**
 * 生成文章配图素材。
 * @param contentItemId 内容作品标识。
 * @param payload 图片提示词和上下文。
 * @returns 生成后的图片信息，会触发后端素材生成动作。
 */
export function generateArticleImage(contentItemId: ContentItemId, payload: ArticleGenerateImagePayload) {
  return apiPostJson<ArticleImageResult>("/material/articleImage/generate", payload, {
    query: { contentItemId: String(contentItemId) },
  });
}
