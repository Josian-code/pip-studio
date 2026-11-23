import { renderHostedWorkbenchPreview, useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { computed, reactive, ref } from "vue";

import {
  BASE_PREVIEW_QUOTE_ACCENT,
  BASE_PREVIEW_QUOTE_BG,
  STREAM_GENERATION_STAGE,
  STREAM_STAGES as streamStages,
  TABLE_HEADER_THEME_VALUE,
} from "../../config";
import {
  normalizeContentPlan,
  normalizeContentPlanComponentPlan,
  normalizeContentPlanVisualPlan,
} from "../../lib/contentPlan";
import { extractContentTitle } from "../../lib/contentTitle";
import { hasMeaningfulEditorContent } from "../../lib/htmlSourceBlocks";
import { extractManualDraftOutline } from "../../lib/manualOutline";
import { streamContentWordCount } from "../../lib/streamQuality";
import { blankStreamPreviewDocument, emptyStreamPreviewDocument } from "../../lib/streamUiState";
import { isAssetTemplateKind } from "../../lib/templateAssetKind";

const DEFAULT_STREAM_EDITOR_UNLOCK_STAGES: Set<string> = new Set([
  STREAM_GENERATION_STAGE.evaluateQuality,
  STREAM_GENERATION_STAGE.saveArticle,
  STREAM_GENERATION_STAGE.inlineImages,
]);
const MANUAL_STREAM_STAGE_KEYS: Set<string> = new Set([
  STREAM_GENERATION_STAGE.generateDraft,
  STREAM_GENERATION_STAGE.saveArticle,
  STREAM_GENERATION_STAGE.completed,
]);

type RefLike<T = unknown> = {
  value: T;
};

type StreamVisualPlanLike = {
  enabled?: unknown | undefined;
  images?: unknown[] | undefined;
};

type StreamContentPlanLike = {
  editorBrief?: {
    visualPlan?: StreamVisualPlanLike | null | undefined;
  } | null;
  editor_brief?: {
    visual_plan?: StreamVisualPlanLike | null | undefined;
  } | null;
  visualPlan?: StreamVisualPlanLike | null | undefined;
  visual_plan?: StreamVisualPlanLike | null | undefined;
};

type StreamLike = {
  active?: unknown | undefined;
  articleId?: unknown | undefined;
  articleTitle?: string | undefined;
  completed?: unknown | undefined;
  contentFormat?: string | undefined;
  contentPlan?: unknown | undefined;
  failed?: unknown | undefined;
  firstTextReceived?: unknown | undefined;
  markdown?: string | undefined;
  persistedMarkdown?: string | undefined;
  persistedTitle?: string | undefined;
  previewDoc?: string | undefined;
  stage?: string | undefined;
};

type FormLike = {
  runQualityCheck?: unknown | undefined;
  sourceType?: string | undefined;
  templateKind?: unknown | undefined;
};

type ModeCopyLike = Record<string, { title?: unknown }>;

export type StreamPlanStateOptions = {
  outlineSource?: RefLike<(() => string) | null> | undefined;
  editingArticleId?: RefLike<unknown> | undefined;
  form?: FormLike | undefined;
  modeCopy?: ModeCopyLike | undefined;
  stream?: StreamLike | undefined;
};

export type StreamPreviewDisplayStateOptions = {
  form?: FormLike | undefined;
  isEditingDraft?: RefLike<unknown> | undefined;
  previewOnlyWorkbench?: boolean | undefined;
  stream?: StreamLike | undefined;
  unlockStages?: Set<unknown> | undefined;
};

export type StreamDocumentStateOptions = {
  stream?: StreamLike | undefined;
};

export type StreamEditorLabelsOptions = {
  previewOnlyWorkbench?: unknown | undefined;
  stream?: StreamLike | undefined;
  streamEditorReady?: RefLike<unknown> | undefined;
  useComposedTemplatePreview?: RefLike<unknown> | undefined;
  workbenchViewMode?: RefLike<unknown> | undefined;
};

export function useWriterPreviewUiState() {
  return {
    workbenchViewMode: ref("preview"),
    previewAiOpen: ref(false),
    previewAiLoading: ref(false),
    previewAiMode: ref("polish"),
    previewAiInstruction: ref(""),
    previewAiSelectedText: ref(""),
    previewLinkOpen: ref(false),
    previewLinkHref: ref("https://"),
    previewToolbarPalette: ref(""),
    previewToolbarBlockValue: ref("paragraph"),
    previewToolbarFontSizeValue: ref("16px"),
    previewCustomTextColor: ref("#1d1d1f"),
    previewCustomHighlightColor: ref("#fff3bf"),
    previewCustomQuoteBgColor: ref(BASE_PREVIEW_QUOTE_BG),
    previewCustomQuoteAccentColor: ref(BASE_PREVIEW_QUOTE_ACCENT),
    previewQuoteAccentEnabled: ref(false),
    previewCustomTableHeaderColor: ref("#f5f7ff"),
    previewImageFileInput: ref(null),
    previewImageOpen: ref(false),
    previewImageAlt: ref("配图"),
    previewImagePrompt: ref(""),
    previewImagePreviewUrl: ref(""),
    previewImagePreviewName: ref(""),
    previewImageLoading: ref(false),
    previewImageUploading: ref(false),
    previewLargeImageOpen: ref(false),
    previewLargeImageSrc: ref(""),
    previewLargeImageAlt: ref("正文配图"),
    inlineImageRetryingIds: reactive<Record<string, boolean>>({}),
    planImageFileInput: ref(null),
    planImageRegenerateOpen: ref(false),
    planImageRegenerateLoading: ref(false),
    planImageUploadLoading: ref(false),
    planImageRegenerateTarget: ref(null),
    planImageEditMode: ref("prompt"),
    planImageEditSectionIndex: ref(1),
    planImageEditParagraphIndex: ref(1),
    planImageEditPrompt: ref(""),
    planImageEditWidthPercent: ref(100),
    planImageReplacementFile: ref(null),
    planImageReplacementPreviewUrl: ref(""),
    planImageReplacementName: ref(""),
    previewTableOpen: ref(false),
    previewTableRows: ref(3),
    previewTableCols: ref(3),
    previewTableHeaderColor: ref(TABLE_HEADER_THEME_VALUE),
  };
}

export function useStreamPlanState(options: StreamPlanStateOptions = {}) {
  const stream = options.stream;
  const form = options.form;
  const editingArticleId = options.editingArticleId;
  const modeCopy = options.modeCopy || {};

  const visibleStreamStages = computed(() => {
    const visualPlan = normalizeContentPlanVisualPlan(stream?.contentPlan);
    const imageCount = Array.isArray(visualPlan?.["images"]) ? visualPlan["images"].length : 0;
    const showInlineImages = Boolean(visualPlan?.["enabled"] || imageCount);
    return streamStages.filter((item) => {
      if (String(form?.sourceType || "").trim() === "manual") return MANUAL_STREAM_STAGE_KEYS.has(item.key);
      if (item.key === STREAM_GENERATION_STAGE.postDraftReduceAi) return form?.runQualityCheck;
      if (item.key === STREAM_GENERATION_STAGE.inlineImages) return showInlineImages;
      return true;
    });
  });
  const streamContentPlan = computed(() => normalizeContentPlan(stream?.contentPlan));
  const streamContentPlanHighlights = computed(() => {
    const plan = streamContentPlan.value;
    if (!plan) return [];
    return [
      { label: "核心判断", value: plan["coreThesis"] },
      { label: "读者收获", value: plan["readerPayoff"] },
      { label: "避开套路", value: plan["avoidPattern"] },
    ].filter((item) => String(item.value || "").trim());
  });
  const streamContentPlanSections = computed(() => streamContentPlan.value?.["sections"] || []);
  const streamContentPlanSummaryPoints = computed(() => streamContentPlan.value?.["summaryPoints"] || []);
  const streamContentPlanComponentPlan = computed(() =>
    normalizeContentPlanComponentPlan(streamContentPlan.value || stream?.contentPlan)
  );
  const streamContentPlanComponentItems = computed(() => streamContentPlanComponentPlan.value?.["items"] || []);
  const streamContentPlanVisualPlan = computed(() =>
    normalizeContentPlanVisualPlan(streamContentPlan.value || stream?.contentPlan)
  );
  const streamContentPlanImageItems = computed(() => streamContentPlanVisualPlan.value?.["images"] || []);
  const manualDraftOutlineItems = computed(() => stream?.active ? [] :
    extractManualDraftOutline(options.outlineSource?.value?.() ?? stream?.markdown, stream?.contentFormat));
  const isManualDraft = computed(() => String(form?.sourceType || "").trim() === "manual");
  const currentWritingModeLabel = computed(() => {
    const sourceType = String(form?.sourceType || "");
    return modeCopy?.[sourceType]?.title || "全新创作";
  });
  const showStreamSteps = computed(
    () =>
      stream?.active || stream?.completed || stream?.failed || Boolean(stream?.articleId) || !editingArticleId?.value
  );

  return {
    currentWritingModeLabel,
    isManualDraft,
    manualDraftOutlineItems,
    showStreamSteps,
    streamContentPlan,
    streamContentPlanComponentItems,
    streamContentPlanComponentPlan,
    streamContentPlanHighlights,
    streamContentPlanImageItems,
    streamContentPlanSections,
    streamContentPlanSummaryPoints,
    streamContentPlanVisualPlan,
    visibleStreamStages,
  };
}

export function useStreamPreviewDisplayState(options: StreamPreviewDisplayStateOptions = {}) {
  const host = useWriterWorkbenchHost();
  const stream = options.stream;
  const form = options.form;
  const isEditingDraft = options.isEditingDraft;
  const previewOnlyWorkbench = options.previewOnlyWorkbench !== false;
  const unlockStages = options.unlockStages || DEFAULT_STREAM_EDITOR_UNLOCK_STAGES;

  const isHtmlStreamMode = computed(() => stream?.contentFormat === "html");
  const showStream = computed(() => Boolean(stream?.active || stream?.completed || stream?.failed));
  const useComposedTemplatePreview = computed(() =>
    Boolean(previewOnlyWorkbench && isHtmlStreamMode.value && isAssetTemplateKind(form?.templateKind))
  );
  const streamEditorReady = computed(
    () => host ? !host.readOnly.value && !stream?.active :
      Boolean(isEditingDraft?.value) ||
      Boolean(stream?.completed) ||
      Boolean(stream?.failed && (String(stream?.markdown || "").trim() || stream?.articleId)) ||
      Boolean(unlockStages.has(String(stream?.stage || "")) && String(stream?.markdown || "").trim()) ||
      Boolean(!stream?.active && (String(stream?.markdown || "").trim() || stream?.articleId))
  );
  const previewInlineEditEnabled = computed(() => isHtmlStreamMode.value && streamEditorReady.value);
  const previewToolbarVisible = computed(() => isHtmlStreamMode.value && showStream.value);
  const streamEditorMaskVisible = computed(() => Boolean(stream?.active && !stream?.firstTextReceived));
  const streamWaitingFirstToken = computed(() => Boolean(stream?.active && !stream?.firstTextReceived));
  const emptyPreviewDoc = computed(() => emptyStreamPreviewDocument());
  const blankPreviewDoc = computed(() => host ? renderHostedWorkbenchPreview("", stream?.articleTitle || "") : blankStreamPreviewDocument());
  const streamPreviewSrcdoc = computed(() => {
    if (streamWaitingFirstToken.value && !stream?.previewDoc) {
      return blankPreviewDoc.value;
    }
    if (streamEditorReady.value && !hasMeaningfulEditorContent(stream?.markdown, stream?.contentFormat)) {
      return blankPreviewDoc.value;
    }
    return stream?.previewDoc || emptyPreviewDoc.value;
  });

  return {
    blankPreviewDoc,
    isHtmlStreamMode,
    previewInlineEditEnabled,
    previewToolbarVisible,
    showStream,
    streamEditorMaskVisible,
    streamEditorReady,
    streamPreviewSrcdoc,
    streamWaitingFirstToken,
    useComposedTemplatePreview,
  };
}

export function useStreamDocumentState(options: StreamDocumentStateOptions = {}) {
  const host = useWriterWorkbenchHost();
  const stream = options.stream;

  const streamDisplayTitle = computed(() => {
    if (host) return stream?.articleTitle || "未命名文章";
    const extractedTitle = extractContentTitle(stream?.markdown || "", stream?.contentFormat || "", "");
    return extractedTitle || stream?.articleTitle || stream?.persistedTitle || "正在生成标题";
  });
  const streamWordCount = computed(() => streamContentWordCount(stream?.markdown || ""));
  const streamNeedsSync = computed(() =>
    Boolean(
      stream?.articleId &&
      ((stream?.markdown || "") !== (stream?.persistedMarkdown || "") ||
        (streamDisplayTitle.value || "") !== (stream?.persistedTitle || ""))
    )
  );

  return {
    streamDisplayTitle,
    streamNeedsSync,
    streamWordCount,
  };
}

export function useStreamEditorLabels(options: StreamEditorLabelsOptions = {}) {
  const stream = options.stream;
  const streamEditorReady = options.streamEditorReady;
  const useComposedTemplatePreview = options.useComposedTemplatePreview;
  const workbenchViewMode = options.workbenchViewMode;
  const previewOnlyWorkbench = Boolean(options.previewOnlyWorkbench);

  const streamSaveText = computed(() => "保存草稿");
  const streamSaveInlineLabel = computed(() => (streamEditorReady?.value ? streamSaveText.value : ""));
  const streamEditorCardTitle = computed(() => {
    if (workbenchViewMode?.value === "preview") {
      return streamEditorReady?.value ? "辅助正文编辑" : "生成中的正文";
    }
    return streamEditorReady?.value ? "可视化正文编辑" : "生成中的可视化正文";
  });
  const previewCardTitle = computed(() => "生成结果预览");
  const previewInteractionHint = computed(() => {
    if (useComposedTemplatePreview?.value) {
      return streamEditorReady?.value
        ? "选择正文块后插入模板组件，也可拖拽到指定位置。"
        : "按完整模板刷新预览，保留图标、标题装饰和编号组件。";
    }
    return "生成后可在预览里直接编辑。";
  });
  const streamEditorHint = computed(() => {
    if (previewOnlyWorkbench) {
      if (useComposedTemplatePreview?.value) {
        if (streamEditorReady?.value) {
          return "左侧选组件，右侧编辑成品预览。";
        }
        return "优先展示完整模板效果。";
      }
      if (streamEditorReady?.value) {
        return "在预览上编辑正文。";
      }
      if (stream?.failed) {
        return "已保留本轮生成内容。";
      }
      return "在预览上编辑正文。";
    }
    if (streamEditorReady?.value) {
      if (stream?.articleId) {
        return "支持富文本、图片拖拽、AI 改写和光标扩写。";
      }
      return "保存为草稿后可继续改写、上传图片和发布。";
    }
    if (stream?.failed) {
      return "已保留本轮生成内容。";
    }
    return "生成时同步预览，完成后进入编辑。";
  });

  return {
    previewCardTitle,
    previewInteractionHint,
    streamEditorCardTitle,
    streamEditorHint,
    streamSaveInlineLabel,
    streamSaveText,
  };
}
