import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { computed, unref, type Ref } from "vue";

import { PREVIEW_AI_PRESETS, STREAM_GENERATION_STAGE } from "../../config";
import type {
  ArticleComposerPanelProps,
  ArticleWriterRuntimeAction,
  ArticleWriterViewBindingOptions,
  ArticleWriterViewStateRefs,
  ColorPresetOption,
  ContentPlan,
  ContentPlanComponentItem,
  ContentPlanHighlight,
  ContentPlanImageItem,
  ContentPlanPanelState,
  ContentPlanSection,
  CreationModeEntryTuple,
  ImageTitleResolver,
  PreviewFrameSetter,
  SelectOption,
  TemplateAssetPack,
  TemplateThemeColors,
  UploadListItem,
  WriterEditorCardProps,
  WriterMetaCardProps,
  WriterPreviewModalsProps,
  WriterResultWorkbenchProps,
  WriterScoreCardProps,
  WriterStreamActionsProps,
  WritingTipItem,
} from "../../types/articleWriterViewTypes";
import type { ArticleFormState, ArticleStreamState, WordCountOption } from "./articleCreationRuntimeTypes";
import type { StreamQualityDistribution, StreamQualityHumanizer, StreamQualityParagraph } from "./streamQualityTypes";

function refValue(source: Ref<unknown> | undefined) {
  return source?.value;
}

function callAction(action: ArticleWriterRuntimeAction | undefined, ...args: unknown[]) {
  return action?.(...args);
}

const ARTICLE_PLAN_LOADING_STAGES: Set<string> = new Set([STREAM_GENERATION_STAGE.planOutline]);

export function useArticleWriterViewBindings(options: ArticleWriterViewBindingOptions = {}) {
  const host = useWriterWorkbenchHost();
  const {
    stream = {},
    form = {},
    state = {} as ArticleWriterViewStateRefs,
    derived = {},
    constants = {},
    helpers = {},
    actions = {},
  } = options;

  const writerStreamActionsProps = computed<WriterStreamActionsProps>(() => ({
    active: stream.active as boolean,
    hasTask: Boolean(stream.taskId),
    completed: stream.completed as boolean,
  }));

  const writerStreamActionsEvents = {
    cancel: actions.cancelStream,
    "open-task": actions.openTaskDetail,
    back: actions.backToComposer,
  };

  const writerMetaCardProps = computed<WriterMetaCardProps>(() => ({
    showStreamSteps: unref(derived.showStreamSteps) as boolean,
    stages: unref(derived.visibleStreamStages) as WriterMetaCardProps["stages"],
    stepClass: helpers.stepClass as WriterMetaCardProps["stepClass"],
    title: unref(derived.streamDisplayTitle) as string,
    writingModeLabel: unref(derived.currentWritingModeLabel) as string,
    isManualDraft: unref(derived.isManualDraft) as boolean,
    wordCountLabel: unref(derived.selectedWordCountLabel) as string,
    wordCount: unref(derived.streamWordCount) as string | number,
    selectedTemplateCategory: unref(derived.selectedTemplateCategory) as string,
    templateCategoryOptions: unref(derived.templateCategoryOptions) as SelectOption[],
    templateValue: `${form.templateKind}|${form.templateKey}`,
    templateOptions: unref(derived.filteredTemplateOptions) as SelectOption[],
  }));

  const writerMetaCardEvents = {
    "title-change": (value: unknown) => {
      if (host && !host.readOnly.value) stream.articleTitle = String(value || "");
    },
    "template-category-change": actions.handleTemplateCategoryChange,
    "template-change": actions.handleTemplateChange,
  };

  const writerScoreCardProps = computed<WriterScoreCardProps>(() => ({
    scoreTone: unref(derived.streamScoreTone) as string,
    hasScore: unref(derived.streamHasScore) as boolean,
    compositeScore: stream.compositeScore as string | number | null,
    postRefreshing: refValue(state.postReduceQualityRefreshing) as boolean,
    qualityChecking: Boolean(refValue(state.qualityChecking) || host?.document.value.qualityChecking),
    qualityCheckDisabled: Boolean(unref(derived.streamQualityCheckDisabled) || host?.readOnly.value || host?.saving.value
      || host?.document.value.qualityChecking || host?.document.value.humanizing),
    overlayEnabled: refValue(state.qualityOverlayEnabled) as boolean,
    humanizing: Boolean(refValue(state.humanizingDraft) || host?.document.value.humanizing),
    humanizeDisabled: Boolean(unref(derived.streamHumanizeDisabled) || host?.readOnly.value || host?.saving.value
      || host?.document.value.qualityChecking || host?.document.value.humanizing),
    reduceTierOptions: constants.aiReduceTierOptions as WriterScoreCardProps["reduceTierOptions"],
    scoreKicker: unref(derived.streamScoreKicker) as string,
    qualityPercent: unref(derived.streamQualityPercent) as number,
    hasDistribution: unref(derived.streamQualityHasDistribution) as boolean,
    distribution: unref(derived.streamQualityDistribution) as StreamQualityDistribution,
    humanizer: unref(derived.streamQualityHumanizer) as
      | (StreamQualityHumanizer & { labels?: string[] })
      | null
      | undefined,
    caption: unref(derived.streamQualityCaption) as string,
    qualityStale: unref(derived.streamQualityStale) as boolean,
    paragraphs: unref(derived.streamQualityParagraphs) as StreamQualityParagraph[],
  }));

  const writerScoreCardEvents = {
    "cancel-quality": actions.cancelStreamQualityScore,
    "cancel-reduce": actions.cancelAiReduction,
    "refresh-quality": () => callAction(actions.refreshStreamQualityScore),
    "toggle-overlay": actions.toggleQualityOverlay,
    reduce: actions.handleAiReduceDropdown,
  };

  const writerEditorCardProps = computed<WriterEditorCardProps>(() => ({
    title: unref(derived.streamEditorCardTitle) as string,
    editorKey: `stream-editor-${stream.articleId || "new"}-${stream.contentFormat || "markdown"}-${refValue(state.streamEditorRenderVersion)}`,
    articleId: unref(derived.streamEditorReady) ? (stream as ArticleStreamState).articleId : null,
    contentFormat: ((stream as ArticleStreamState).contentFormat || "markdown") as string,
    readOnly: !unref(derived.streamEditorReady),
    streaming: stream.active as boolean,
    streamingMask: unref(derived.streamEditorMaskVisible) as boolean,
    templateThemeColors: unref(derived.selectedTemplateThemeColors) as TemplateThemeColors,
    placeholder: unref(derived.streamEditorReady) ? "开始继续编辑正文" : "正文会在这里一边生成一边变成可视化内容",
    qualityParagraphs: unref(derived.streamQualityParagraphs) as StreamQualityParagraph[],
    qualityOverlayEnabled: refValue(state.qualityOverlayEnabled) as boolean,
  }));

  const writerResultWorkbenchProps = computed<WriterResultWorkbenchProps>(() => ({
    composedTemplatePreview: unref(derived.useComposedTemplatePreview) as boolean,
    showTemplateAssetPalette: unref(derived.showTemplateAssetPalette) as boolean,
    hasPlan: Boolean(unref(derived.streamContentPlan)),
    templateAssetHint: unref(derived.templateAssetPaletteHint) as string,
    templateAssetPack: unref(derived.currentTemplateDisplayPack) as TemplateAssetPack | null,
    templateAssetLoading: unref(derived.currentTemplateAssetLoading) as boolean,
    templateAssetError: unref(derived.currentTemplateAssetError) as string,
    previewTitle: unref(derived.previewCardTitle) as string,
    editorReady: unref(derived.streamEditorReady) as boolean,
    saveLoading: host ? host.saving.value : refValue(state.streamSaving) as boolean,
    saveDisabled: host ? host.readOnly.value || host.saving.value || !host.dirty.value : refValue(state.publishingFromStream) as boolean,
    saveLabel: unref(derived.streamSaveInlineLabel) as string,
    toolbarVisible: unref(derived.previewToolbarVisible) as boolean,
    inlineEditEnabled: unref(derived.previewInlineEditEnabled) as boolean,
    palette: refValue(state.previewToolbarPalette) as string,
    blockValue: refValue(state.previewToolbarBlockValue) as string,
    blockOptions: unref(derived.previewBlockFormatOptions) as SelectOption[],
    fontSizeValue: refValue(state.previewToolbarFontSizeValue) as string,
    fontSizeOptions: unref(derived.previewToolbarFontSizeOptions) as SelectOption[],
    textColorPresets: unref(derived.previewTextColorPresets) as ColorPresetOption[],
    highlightPresets: unref(derived.previewHighlightPresets) as ColorPresetOption[],
    listStyleOptions: unref(derived.previewListStyleOptions) as SelectOption[],
    quoteBgPresetOptions: unref(derived.previewQuoteBgPresetOptions) as ColorPresetOption[],
    quoteAccentEnabled: refValue(state.previewQuoteAccentEnabled) as boolean,
    tableHeaderPresets: unref(derived.previewTableHeaderPresets) as ColorPresetOption[],
    tableThemeGradient: unref(derived.previewTableThemeGradient) as string,
    customTextColor: refValue(state.previewCustomTextColor) as string,
    customHighlightColor: refValue(state.previewCustomHighlightColor) as string,
    customQuoteBgColor: refValue(state.previewCustomQuoteBgColor) as string,
    customQuoteAccentColor: refValue(state.previewCustomQuoteAccentColor) as string,
    customTableHeaderColor: refValue(state.previewCustomTableHeaderColor) as string,
    waitingFirstToken: unref(derived.streamWaitingFirstToken) as boolean,
    streamMessage: (stream as ArticleStreamState).message,
    frameSrcdoc: unref(derived.previewFrameBootDoc) as string,
    blankPreviewDoc: unref(derived.blankPreviewDoc) as string,
    setPreviewFrame: helpers.setPreviewFrame as PreviewFrameSetter,
    plan: unref(derived.streamContentPlan) as ContentPlan | null,
    planHighlights: unref(derived.streamContentPlanHighlights) as ContentPlanHighlight[],
    componentPlan: unref(derived.streamContentPlanComponentPlan) as ContentPlanPanelState | null,
    planComponentItems: unref(derived.streamContentPlanComponentItems) as ContentPlanComponentItem[],
    visualPlan: unref(derived.streamContentPlanVisualPlan) as ContentPlanPanelState | null,
    planImageItems: unref(derived.streamContentPlanImageItems) as ContentPlanImageItem[],
    planSections: unref(derived.streamContentPlanSections) as ContentPlanSection[],
    writingTips: constants.wechatWritingTips as WritingTipItem[],
    manualOutlineItems: unref(derived.manualDraftOutlineItems) as WritingTipItem[],
    streamActive: stream.active as boolean,
    planningActive: Boolean(stream.active && ARTICLE_PLAN_LOADING_STAGES.has(stream.stage as string)),
    continueVisible: !host?.readOnly.value && !stream.active && (stream.status === "canceled" || Boolean(host && !String(stream.markdown || "").trim())),
    imageRegenerateLoading: refValue(state.planImageRegenerateLoading) as boolean,
    imageRegenerateTarget: refValue(state.planImageRegenerateTarget) as ContentPlanImageItem | null,
    imageTitleResolver: helpers.planImageTitle as ImageTitleResolver,
  }));

  const writerResultWorkbenchEvents = {
    "cancel-generation": actions.cancelStream,
    "continue-generation": () => {
      if (refValue(state.submitting)) return;
      actions.submit?.();
    },
    "insert-component": actions.insertTemplateAssetComponent,
    "drag-component": actions.handleTemplateAssetDragStart,
    "drag-end": actions.clearTemplateAssetDragState,
    "save-draft": () => callAction(actions.saveStreamDraft),
    "hold-focus": actions.holdPreviewToolbarFocus,
    "select-start": actions.beginPreviewToolbarSelectInteraction,
    "select-end": actions.endPreviewToolbarSelectInteraction,
    "heading-change": actions.handlePreviewHeadingChange,
    "font-size-change": actions.handlePreviewFontSizeChange,
    "run-command": actions.runPreviewToolbarCommand,
    "toggle-palette": actions.openPreviewToolbarPalette,
    "text-color": actions.applyPreviewTextColor,
    "highlight-color": actions.applyPreviewHighlightColor,
    "list-style": actions.applyPreviewListStyle,
    "quote-preset": actions.pickPreviewQuotePreset,
    "quote-background": actions.pickPreviewQuoteBackground,
    "quote-accent": actions.pickPreviewQuoteAccent,
    "quote-accent-enabled": actions.pickPreviewQuoteAccentEnabled,
    "table-header-color": actions.pickPreviewTableHeaderColor,
    "copy-article": actions.copyStreamArticleContent,
    "download-article": actions.downloadStreamArticleContent,
    "frame-load": actions.handlePreviewFrameLoad,
    "scroll-image": actions.scrollPreviewToPlanImage,
    "edit-image": actions.openPlanImageRegenerateDialog,
    "scroll-component": actions.scrollPreviewToPlanComponent,
    "scroll-section": actions.scrollPreviewToPlanSection,
  };

  const writerPreviewModalsProps = computed(() => {
    const planImageTarget = refValue(state.planImageRegenerateTarget);
    const preset = PREVIEW_AI_PRESETS[refValue(state.previewAiMode) as keyof typeof PREVIEW_AI_PRESETS];
    return {
      previewAiOpen: refValue(state.previewAiOpen) as boolean,
      previewAiCanHandoff: Boolean(host && !host.readOnly.value && preset?.operation === "rewrite"),
      previewAiInstruction: refValue(state.previewAiInstruction) as string,
      previewAiTitle: unref(derived.previewAiTitle) as string,
      previewAiLoading: refValue(state.previewAiLoading) as boolean,
      previewAiSelectedText: refValue(state.previewAiSelectedText) as string,
      previewLargeImageOpen: refValue(state.previewLargeImageOpen) as boolean,
      previewLargeImageTitle: (refValue(state.previewLargeImageAlt) || "图片预览") as string,
      previewLargeImageSrc: refValue(state.previewLargeImageSrc) as string,
      previewLargeImageAlt: (refValue(state.previewLargeImageAlt) || "正文配图") as string,
      planImageOpen: refValue(state.planImageRegenerateOpen) as boolean,
      planImageMode: refValue(state.planImageEditMode) as string,
      planImageSectionIndex: refValue(state.planImageEditSectionIndex) as number,
      planImageParagraphIndex: refValue(state.planImageEditParagraphIndex) as number,
      planImagePrompt: refValue(state.planImageEditPrompt) as string,
      planImageWidthPercent: refValue(state.planImageEditWidthPercent) as number,
      planImageTarget: planImageTarget as ContentPlanImageItem | null,
      planImageTitle: planImageTarget
        ? (helpers.planImageTitle as ImageTitleResolver)(planImageTarget as ContentPlanImageItem)
        : "",
      planImagePositionLabel: (planImageTarget
        ? (helpers.contentPlanImagePositionLabel as ArticleWriterRuntimeAction)(
            (helpers.currentPlanImageDraft as ArticleWriterRuntimeAction)()
          )
        : "") as string,
      planImageReplacementFile: refValue(state.planImageReplacementFile) as UploadListItem | File | null,
      planImageReplacementPreviewUrl: refValue(state.planImageReplacementPreviewUrl) as string,
      planImageReplacementName: refValue(state.planImageReplacementName) as string,
      planImageRegenerateLoading: refValue(state.planImageRegenerateLoading) as boolean,
      planImageUploadLoading: refValue(state.planImageUploadLoading) as boolean,
      previewTableOpen: refValue(state.previewTableOpen) as boolean,
      previewTableRows: refValue(state.previewTableRows) as number,
      previewTableCols: refValue(state.previewTableCols) as number,
      previewTableHeaderColor: refValue(state.previewTableHeaderColor) as string,
      previewCustomTableHeaderColor: refValue(state.previewCustomTableHeaderColor) as string,
      previewTableHeaderPresets: unref(derived.previewTableHeaderPresets) as ColorPresetOption[],
      previewTableThemeGradient: unref(derived.previewTableThemeGradient) as string,
      previewImageOpen: refValue(state.previewImageOpen) as boolean,
      previewImageAlt: refValue(state.previewImageAlt) as string,
      previewImagePrompt: refValue(state.previewImagePrompt) as string,
      previewImagePreviewUrl: refValue(state.previewImagePreviewUrl) as string,
      previewImagePreviewName: refValue(state.previewImagePreviewName) as string,
      previewImageLoading: refValue(state.previewImageLoading) as boolean,
      previewImageUploading: refValue(state.previewImageUploading) as boolean,
      previewLinkOpen: refValue(state.previewLinkOpen) as boolean,
      previewLinkHref: refValue(state.previewLinkHref) as string,
    } satisfies WriterPreviewModalsProps;
  });

  const writerPreviewModalsEvents = {
    "update:previewAiOpen": (value: unknown) => {
      state.previewAiOpen.value = value;
    },
    "update:previewAiInstruction": (value: unknown) => {
      state.previewAiInstruction.value = value;
    },
    "update:previewLargeImageOpen": (value: unknown) => {
      state.previewLargeImageOpen.value = value;
    },
    "update:planImageOpen": (value: unknown) => {
      state.planImageRegenerateOpen.value = value;
    },
    "update:planImageMode": (value: unknown) => {
      state.planImageEditMode.value = value;
    },
    "update:planImageSectionIndex": (value: unknown) => {
      state.planImageEditSectionIndex.value = value;
    },
    "update:planImageParagraphIndex": (value: unknown) => {
      state.planImageEditParagraphIndex.value = value;
    },
    "update:planImagePrompt": (value: unknown) => {
      state.planImageEditPrompt.value = value;
    },
    "update:planImageWidthPercent": (value: unknown) => {
      state.planImageEditWidthPercent.value = value;
    },
    "update:previewTableOpen": (value: unknown) => {
      state.previewTableOpen.value = value;
    },
    "update:previewTableRows": (value: unknown) => {
      state.previewTableRows.value = value;
    },
    "update:previewTableCols": (value: unknown) => {
      state.previewTableCols.value = value;
    },
    "update:previewTableHeaderColor": (value: unknown) => {
      state.previewTableHeaderColor.value = value;
    },
    "update:previewCustomTableHeaderColor": (value: unknown) => {
      state.previewCustomTableHeaderColor.value = value;
    },
    "update:previewImageOpen": (value: unknown) => {
      state.previewImageOpen.value = value;
    },
    "update:previewImageAlt": (value: unknown) => {
      state.previewImageAlt.value = value;
    },
    "update:previewImagePrompt": (value: unknown) => {
      state.previewImagePrompt.value = value;
    },
    "update:previewLinkOpen": (value: unknown) => {
      state.previewLinkOpen.value = value;
    },
    "update:previewLinkHref": (value: unknown) => {
      state.previewLinkHref.value = value;
    },
    "run-preview-ai": actions.runPreviewAi,
    "submit-plan-image-edit": actions.submitPlanImageEdit,
    "switch-plan-image-edit-mode": actions.switchPlanImageEditMode,
    "choose-plan-image-file": actions.choosePlanImageReplacementFile,
    "insert-preview-table": actions.insertPickedPreviewTable,
    "choose-local-preview-image": actions.chooseLocalPreviewImage,
    "generate-preview-ai-image": actions.generatePreviewAiImage,
    "insert-generated-preview-image": actions.insertGeneratedPreviewImage,
    "submit-preview-link": actions.submitPreviewLinkHref,
  };

  const articleComposerPanelProps = computed<ArticleComposerPanelProps>(() => ({
    form: form as ArticleFormState,
    creationModeEntries: unref(derived.articleCreationModeEntries) as CreationModeEntryTuple[],
    creatingBlankDraft: refValue(state.creatingBlankDraft) as boolean,
    fileList: refValue(state.fileList) as UploadListItem[],
    beforeUpload: actions.beforeUpload as ArticleComposerPanelProps["beforeUpload"],
    clearFiles: actions.clearFiles as ArticleComposerPanelProps["clearFiles"],
    hotspotSelectOptions: unref(derived.hotspotSelectOptions) as SelectOption[],
    selectedTemplateCategory: unref(derived.selectedTemplateCategory) as string,
    templateCategoryOptions: unref(derived.templateCategoryOptions) as SelectOption[],
    filteredTemplateOptions: unref(derived.filteredTemplateOptions) as SelectOption[],
    wordCountOptions: constants.wordCountOptions as WordCountOption[],
    tailRiskModeOptions: constants.tailRiskModeOptions as SelectOption[],
    submitting: refValue(state.submitting) as boolean,
  }));

  const articleComposerPanelEvents = {
    "open-sticker": actions.openStickerCreator,
    "pick-mode": actions.pickMode,
    "create-blank": actions.createBlankDraft,
    "hotspot-change": actions.handleHotspotChange,
    "hotspot-scroll": actions.handleHotspotDropdownScroll,
    "template-category-change": actions.handleTemplateCategoryChange,
    "template-change": actions.handleTemplateChange,
    "update-form-field": actions.updateComposerFormField,
    submit: actions.submit,
  };

  return {
    writerStreamActionsProps,
    writerStreamActionsEvents,
    writerMetaCardProps,
    writerMetaCardEvents,
    writerScoreCardProps,
    writerScoreCardEvents,
    writerEditorCardProps,
    writerResultWorkbenchProps,
    writerResultWorkbenchEvents,
    writerPreviewModalsProps,
    writerPreviewModalsEvents,
    articleComposerPanelProps,
    articleComposerPanelEvents,
  };
}
