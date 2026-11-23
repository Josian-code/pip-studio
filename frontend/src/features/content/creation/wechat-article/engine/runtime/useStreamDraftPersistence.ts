import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { saveArticleEdit } from "@/features/content/editor";

import { saveArticleDraft } from "../../api";
import { qualityPayloadMode } from "../../lib/qualityPayload";

type ArticleId = string | number | null;

type RefLike<T> = {
  value: T;
};

type TemplateOption = {
  scope?: string | undefined;
};

type StreamQualityPayload = {
  label?: string | undefined;
  scoreSource?: string | undefined;
  detectionSource?: string | undefined;
  llmDetection?: {
    diagnosisSource?: string | undefined;
  };
  compositeScore?: number | null | undefined;
  sections?: unknown[] | undefined;
  paragraphs?: unknown[] | undefined;
  distribution?: unknown | undefined;
  humanizer?: unknown | undefined;
};

type SavedArticlePayload = {
  contentItemId?: ArticleId | undefined;
  id?: ArticleId | undefined;
  title?: string | undefined;
  markdownContent?: string | undefined;
  htmlContent?: string | undefined;
  sourcePayload?: {
    contentFormat?: string | undefined;
    contentPlan?: unknown | undefined;
  };
  quality?: StreamQualityPayload | undefined;
  contentPlan?: unknown | undefined;
  status?: string | undefined;
};

type StreamDraftSaveResult = {
  article?: SavedArticlePayload | undefined;
  previewDoc?: string | undefined;
  message?: string | undefined;
};

interface StreamDraftRecord {
  [key: string]: unknown;
}

interface StreamDraftState extends StreamDraftRecord {
  articleId?: ArticleId | undefined;
  articleTitle?: string | undefined;
  contentFormat?: string | undefined;
  markdown?: string | undefined;
  taskId?: ArticleId | undefined;
  persistedMarkdown?: string | undefined;
  persistedTitle?: string | undefined;
  persistedContentFormat?: string | undefined;
  rawContent?: string | undefined;
  firstTextReceived?: boolean | undefined;
  previewDoc?: string | undefined;
  qualityLabel?: string | undefined;
  qualitySource?: string | undefined;
  qualityMode?: string | undefined;
  compositeScore?: unknown | undefined;
  qualitySections?: unknown[] | undefined;
  qualityParagraphs?: unknown[] | undefined;
  qualityDistribution?: unknown | undefined;
  qualityHumanizer?: unknown | undefined;
  contentPlan?: unknown | undefined;
  completed?: boolean | undefined;
  failed?: boolean | undefined;
  status?: string | undefined;
  stage?: string | undefined;
  message?: string | undefined;
}

interface StreamDraftForm extends StreamDraftRecord {
  sourceType?: unknown | undefined;
  templateKey?: unknown | undefined;
  templateKind?: unknown | undefined;
  templateLabel?: unknown | undefined;
  themeName?: unknown | undefined;
}

type NotifyApi = {
  success: (message: string) => void;
  error: (message: string) => void;
};

export interface StreamDraftPersistenceOptions {
  stream?: StreamDraftState | undefined;
  form?: StreamDraftForm | undefined;
  streamSaving?: RefLike<boolean> | undefined;
  publishingFromStream?: RefLike<boolean> | undefined;
  streamNeedsSync?: RefLike<boolean> | undefined;
  selectedTemplateOption?: RefLike<TemplateOption | null | undefined> | undefined;
  getTitle?: (() => string) | undefined;
  normalizeHtmlSource?: ((html: string, fallbackTitle: string) => string) | undefined;
  hasMeaningfulContent?: ((content: string, contentFormat: string) => boolean) | undefined;
  syncNewArticleRoute?: ((articleId: ArticleId) => Promise<unknown> | unknown) | undefined;
  navigateToPublish?: ((articleId: ArticleId) => Promise<unknown> | unknown) | undefined;
  notify?: NotifyApi | undefined;
}

type SaveStreamDraftOptions = {
  silent?: boolean | undefined;
  syncRoute?: boolean | undefined;
};

function errorMessage(error: unknown, fallback: string) {
  return error instanceof Error ? error.message || fallback : fallback;
}

export function useStreamDraftPersistence(options: StreamDraftPersistenceOptions = {}) {
  const host = useWriterWorkbenchHost();
  const {
    stream,
    form,
    streamSaving,
    publishingFromStream,
    streamNeedsSync,
    selectedTemplateOption,
    getTitle,
    normalizeHtmlSource,
    hasMeaningfulContent,
    syncNewArticleRoute,
    navigateToPublish,
    notify,
  } = options;

  const draftStream = stream as StreamDraftState;
  const draftForm = form as StreamDraftForm;
  const streamSavingRef = streamSaving as RefLike<boolean>;
  const publishingFromStreamRef = publishingFromStream as RefLike<boolean>;
  const streamNeedsSyncRef = streamNeedsSync as RefLike<boolean>;
  const templateOptionRef = selectedTemplateOption as RefLike<TemplateOption | null | undefined>;
  const readTitle = getTitle as () => string;
  const normalizeSource = normalizeHtmlSource as (html: string, fallbackTitle: string) => string;
  const hasContent = hasMeaningfulContent as (content: string, contentFormat: string) => boolean;
  const syncRoute = syncNewArticleRoute as (articleId: ArticleId) => Promise<unknown> | unknown;
  const publishRoute = navigateToPublish as (articleId: ArticleId) => Promise<unknown> | unknown;
  const notifier = notify as NotifyApi;

  async function saveStreamDraft(options: SaveStreamDraftOptions = {}) {
    const { silent = false, syncRoute: shouldSyncRoute = true } = options;
    if (host && (host.readOnly.value || host.saving.value)) return false;
    streamSavingRef.value = true;
    try {
      const title = readTitle() || draftStream.articleTitle || "未命名文章";
      if (host) {
        const saved = { title, html: draftStream.markdown || "" };
        const ok = await host.save(saved);
        if (ok) {
          draftStream.persistedMarkdown = saved.html;
          draftStream.persistedTitle = saved.title;
          draftStream.persistedContentFormat = "html";
          if (!silent) notifier.success("正文已保存");
        }
        return ok;
      }
      const payload = {
        title,
        summary: "",
        markdownContent: draftStream.contentFormat === "html" ? "" : draftStream.markdown,
        htmlContent: draftStream.contentFormat === "html" ? draftStream.markdown : "",
        contentFormat: draftStream.contentFormat,
        themeName: String(draftForm.themeName || "professional-clean"),
        templateScope: templateOptionRef.value?.scope || "system",
        templateKind: String(draftForm.templateKind || "system_theme"),
        templateKey: String(draftForm.templateKey || draftForm.themeName || "professional-clean"),
        templateLabel: String(draftForm.templateLabel || ""),
      };
      const result = (
        draftStream.articleId
          ? await saveArticleEdit(draftStream.articleId, payload)
          : await saveArticleDraft({
              ...payload,
              sourceType: draftForm.sourceType,
              taskId: draftStream.taskId,
            })
      ) as StreamDraftSaveResult;
      const savedArticle = result.article || {};
      const previousArticleId = draftStream.articleId;
      const savedContentFormat = savedArticle.sourcePayload?.contentFormat || draftStream.contentFormat;
      const savedHtmlSource =
        savedContentFormat === "html"
          ? normalizeSource(savedArticle.htmlContent || "", savedArticle.title || title)
          : "";
      const currentHtmlSource =
        savedContentFormat === "html" ? normalizeSource(draftStream.markdown || "", savedArticle.title || title) : "";
      const savedSource =
        savedContentFormat === "html"
          ? savedHtmlSource || currentHtmlSource
          : savedArticle.markdownContent || draftStream.markdown || "";
      draftStream.articleId = savedArticle.contentItemId || savedArticle.id || draftStream.articleId || null;
      draftStream.articleTitle = savedArticle.title || title;
      draftStream.contentFormat = savedContentFormat;
      draftStream.markdown = savedSource;
      draftStream.persistedMarkdown = savedSource;
      draftStream.persistedTitle = savedArticle.title || title;
      draftStream.persistedContentFormat = savedContentFormat;
      draftStream.rawContent =
        savedContentFormat === "html"
          ? savedArticle.htmlContent || draftStream.markdown || ""
          : savedArticle.markdownContent || draftStream.markdown || "";
      const savedHasContent = hasContent(savedSource, savedContentFormat || "markdown");
      draftStream.firstTextReceived = savedHasContent;
      draftStream.previewDoc = savedHasContent ? result.previewDoc || draftStream.previewDoc : "";
      draftStream.qualityLabel = savedArticle.quality?.label || "";
      draftStream.qualitySource =
        savedArticle.quality?.scoreSource ||
        savedArticle.quality?.detectionSource ||
        savedArticle.quality?.llmDetection?.diagnosisSource ||
        "";
      draftStream.qualityMode = qualityPayloadMode(savedArticle.quality || {});
      draftStream.compositeScore = savedArticle.quality?.compositeScore ?? null;
      draftStream.qualitySections = savedArticle.quality?.sections || [];
      draftStream.qualityParagraphs = savedArticle.quality?.paragraphs || [];
      draftStream.qualityDistribution = savedArticle.quality?.distribution || null;
      draftStream.qualityHumanizer = savedArticle.quality?.humanizer || null;
      draftStream.contentPlan =
        savedArticle.contentPlan || savedArticle.sourcePayload?.contentPlan || draftStream.contentPlan;
      draftStream.completed = true;
      draftStream.failed = false;
      draftStream.status = savedArticle.status || "draft";
      draftStream.stage = "completed";
      draftStream.message = draftStream.articleId ? "草稿已保存，可以继续编辑。" : draftStream.message;
      if (!previousArticleId && draftStream.articleId && shouldSyncRoute) {
        await syncRoute(draftStream.articleId);
      }
      if (!silent) {
        notifier.success(result.message || "正文已保存");
      }
      return true;
    } catch (error) {
      notifier.error(errorMessage(error, "保存失败"));
      return false;
    } finally {
      streamSavingRef.value = false;
    }
  }

  async function goToPublishFromStream() {
    if (host) { await host.publish(); return; }
    if (!draftStream.articleId) return;
    publishingFromStreamRef.value = true;
    try {
      if (streamNeedsSyncRef.value) {
        const ok = await saveStreamDraft({ silent: true });
        if (!ok) return;
      }
      await publishRoute(draftStream.articleId);
    } finally {
      publishingFromStreamRef.value = false;
    }
  }

  return {
    goToPublishFromStream,
    saveStreamDraft,
  };
}
