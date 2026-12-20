import type { Component, ComponentPublicInstance, Ref } from "vue";

import type {
  ArticleFormState,
  ArticleId,
  ArticleRuntimeRecord,
  ArticleStreamState,
  WordCountOption,
} from "../engine/runtime/articleCreationRuntimeTypes";
import type { StreamEditorMetrics } from "../engine/runtime/usePreviewScrollRuntime";
import type {
  AiReduceDropdownEvent,
  StreamQualityDistribution,
  StreamQualityHumanizer,
  StreamQualityParagraph,
} from "../engine/runtime/streamQualityTypes";
import type { PlanImageLike } from "./planImageTypes";

export type OptionValue = string | number | boolean;

export interface SelectOption extends ArticleRuntimeRecord {
  label?: string | undefined;
  value?: OptionValue | undefined;
}

export interface MenuOption extends SelectOption {
  value?: string | number | undefined;
}

export interface ColorPresetOption extends SelectOption {
  theme?: boolean | undefined;
  value: string;
}

export interface CreationModeEntry extends ArticleRuntimeRecord {
  desc?: string | undefined;
  icon?: Component | undefined;
  title?: string | undefined;
}

export type CreationModeEntryTuple = [string, CreationModeEntry];

export type CssClassValue = string | string[] | Record<string, boolean>;

export interface StreamStageItem extends ArticleRuntimeRecord {
  key: string;
  label?: string | undefined;
}

export type StepClassResolver = (key: string) => string;

export interface ContentPlan extends ArticleRuntimeRecord {
  webSearch?: { completed: boolean; sources: { title: string; url: string }[] } | null;
  avoidPattern?: string | undefined;
  componentPlan?: ContentPlanPanelState | null | undefined;
  componentPrinciple?: string | undefined;
  contentTension?: string | undefined;
  coreThesis?: string | undefined;
  leadAngle?: string | undefined;
  readerPayoff?: string | undefined;
  sections?: ContentPlanSection[] | undefined;
  summaryPoints?: string[] | undefined;
  visualPlan?: ContentPlanPanelState | null | undefined;
}

export interface ContentPlanHighlight extends ArticleRuntimeRecord {
  label?: string | undefined;
  value?: unknown | undefined;
}

export interface ContentPlanSection extends ArticleRuntimeRecord {
  evidenceAnchor?: string | undefined;
  goal?: string | undefined;
  heading?: string | undefined;
  planSectionId?: string | undefined;
  planSectionIndex?: number | undefined;
  sectionRole?: string | undefined;
  suggestedElement?: string | undefined;
  slotReason?: string | undefined;
}

export interface ContentPlanPanelState extends ArticleRuntimeRecord {
  count?: number | undefined;
  decisionReason?: string | undefined;
  enabled?: boolean | undefined;
  skipReason?: string | undefined;
}

export interface ContentPlanComponentItem extends ArticleRuntimeRecord {
  componentId?: string | undefined;
  componentMatchReason?: string | undefined;
  componentType?: string | undefined;
  contentGoal?: string | undefined;
  paragraphIndex?: number | undefined;
  planSectionId?: string | undefined;
  sectionHeading?: string | undefined;
  sectionIndex?: number | undefined;
  title?: string | undefined;
}

export interface ContentPlanImageItem extends PlanImageLike {
  caption?: string | undefined;
  imageId?: string | undefined;
  paragraphIndex?: number | undefined;
  planSectionId?: string | undefined;
  prompt?: string | undefined;
  sectionIndex?: number | undefined;
  title?: string | undefined;
  widthPercent?: number | undefined;
}

export interface WritingTipItem extends ArticleRuntimeRecord {
  sourceIndex?: number;
  desc?: string | undefined;
  label?: string | undefined;
  title?: string | undefined;
}

export type ImageTitleResolver = (image: ContentPlanImageItem | null | undefined) => string;

export interface PreviewFrameRefs {
  [key: string]: unknown;
}

export type PreviewFrameSetter = (ref: Element | ComponentPublicInstance | null, refs?: PreviewFrameRefs) => void;

export type TemplateAssetPack = ArticleRuntimeRecord;

export interface TemplateThemeColors {
  [key: string]: unknown;
}

export type RichEditorExpose = ComponentPublicInstance & {
  $el?: Element | null | undefined;
  focusLogicalBlock?: (
    index: unknown,
    options?: { behavior?: ScrollBehavior; progress?: unknown }
  ) => unknown | undefined;
  getScrollMetrics?: (() => StreamEditorMetrics | null) | undefined;
  insertTemplateAssetHtml?: ((html: string) => unknown) | undefined;
  scrollLogicalBlock?: (
    index: unknown,
    options?: { behavior?: ScrollBehavior; progress?: unknown }
  ) => unknown | undefined;
  scrollToBottom?: (() => unknown) | undefined;
  setScrollRatio?: ((ratio: number) => unknown) | undefined;
  setScrollTop?: ((scrollTop: number) => unknown) | undefined;
};

export interface PublishAccountPayload extends ArticleRuntimeRecord {
  name?: string | null | undefined;
  wechatAuthor?: string | null | undefined;
}

export type PublishAccount = PublishAccountPayload | null;

export interface PublishRequirements extends ArticleRuntimeRecord {
  accountName?: string | undefined;
  message?: string | undefined;
  ready?: boolean | undefined;
}

export interface PublishEditorFormState {
  summary?: string | undefined;
  title?: string | undefined;
}

export interface PublishEditorUiState {
  generatingCover?: boolean | undefined;
  generatingTitles?: boolean | undefined;
  titleCandidateError?: string | undefined;
}

export interface UploadListItem extends ArticleRuntimeRecord {
  name?: string | undefined;
  originFileObj?: Blob | undefined;
  status?: string | undefined;
  uid?: string | undefined;
}

export type BeforeUploadHandler = (file: File) => unknown;

export type WriterStreamActionsProps = {
  active: boolean;
  completed: boolean;
  hasTask: boolean;
};

export type WriterMetaCardProps = {
  isManualDraft: boolean;
  selectedTemplateCategory: string;
  showStreamSteps: boolean;
  stages: StreamStageItem[];
  stepClass: StepClassResolver;
  templateCategoryOptions: SelectOption[];
  templateOptions: SelectOption[];
  templateValue: string;
  title: string;
  wordCount: string | number;
  wordCountLabel: string;
  writingModeLabel: string;
};

export type WriterScoreCardProps = {
  caption: string;
  compositeScore: string | number | null;
  distribution: StreamQualityDistribution;
  hasDistribution: boolean;
  hasScore: boolean;
  humanizeDisabled: boolean;
  humanizer: (StreamQualityHumanizer & { labels?: string[] }) | null | undefined;
  humanizing: boolean;
  overlayEnabled: boolean;
  paragraphs: StreamQualityParagraph[];
  postRefreshing: boolean;
  qualityCheckDisabled: boolean;
  qualityChecking: boolean;
  qualityPercent: number;
  qualityStale: boolean;
  reduceTierOptions: MenuOption[];
  scoreKicker: string;
  scoreTone: string;
};

export type WriterEditorCardProps = {
  articleId: ArticleId;
  contentFormat: string;
  editorKey: string;
  modelValue?: string | undefined;
  placeholder: string;
  qualityOverlayEnabled: boolean;
  qualityParagraphs: StreamQualityParagraph[];
  readOnly: boolean;
  streaming: boolean;
  streamingMask: boolean;
  templateThemeColors: TemplateThemeColors;
  title: string;
};

export type WriterPreviewPaneProps = {
  blankPreviewDoc: string;
  blockOptions: SelectOption[];
  blockValue: string;
  composedTemplatePreview: boolean;
  customHighlightColor: string;
  customQuoteAccentColor: string;
  customQuoteBgColor: string;
  customTableHeaderColor: string;
  customTextColor: string;
  fontSizeOptions: SelectOption[];
  fontSizeValue: string;
  frameSrcdoc: string;
  highlightPresets: ColorPresetOption[];
  inlineEditEnabled: boolean;
  listStyleOptions: SelectOption[];
  palette: string;
  quoteAccentEnabled: boolean;
  quoteBgPresetOptions: ColorPresetOption[];
  setPreviewFrame: PreviewFrameSetter;
  streamActive: boolean;
  streamMessage: string;
  tableHeaderPresets: ColorPresetOption[];
  tableThemeGradient: string;
  textColorPresets: ColorPresetOption[];
  toolbarVisible: boolean;
  waitingFirstToken: boolean;
};

export type WriterResultWorkbenchProps = WriterPreviewPaneProps & {
  componentPlan: ContentPlanPanelState | null;
  continueVisible: boolean;
  editorReady: boolean;
  hasPlan: boolean;
  imageRegenerateLoading: boolean;
  imageRegenerateTarget: ContentPlanImageItem | null;
  imageTitleResolver: ImageTitleResolver;
  manualOutlineItems: WritingTipItem[];
  plan: ContentPlan | null;
  planComponentItems: ContentPlanComponentItem[];
  planHighlights: ContentPlanHighlight[];
  planImageItems: ContentPlanImageItem[];
  planSections: ContentPlanSection[];
  planningActive: boolean;
  previewTitle: string;
  saveDisabled: boolean;
  saveLabel: string;
  saveLoading: boolean;
  showTemplateAssetPalette: boolean;
  streamActive: boolean;
  templateAssetError: string;
  templateAssetHint: string;
  templateAssetLoading: boolean;
  templateAssetPack: TemplateAssetPack | null;
  visualPlan: ContentPlanPanelState | null;
  writingTips: WritingTipItem[];
};

export type WriterPreviewModalsProps = {
  planImageMode: string;
  planImageOpen: boolean;
  planImageParagraphIndex: number;
  planImagePositionLabel: string;
  planImagePrompt: string;
  planImageRegenerateLoading: boolean;
  planImageReplacementFile: UploadListItem | File | null;
  planImageReplacementName: string;
  planImageReplacementPreviewUrl: string;
  planImageSectionIndex: number;
  planImageTarget: ContentPlanImageItem | null;
  planImageTitle: string;
  planImageUploadLoading: boolean;
  planImageWidthPercent: number;
  previewAiInstruction: string;
  previewAiCanHandoff: boolean;
  previewAiLoading: boolean;
  previewAiOpen: boolean;
  previewAiSelectedText: string;
  previewAiTitle: string;
  previewCustomTableHeaderColor: string;
  previewImageAlt: string;
  previewImageLoading: boolean;
  previewImageOpen: boolean;
  previewImagePreviewName: string;
  previewImagePreviewUrl: string;
  previewImagePrompt: string;
  previewImageUploading: boolean;
  previewLargeImageAlt: string;
  previewLargeImageOpen: boolean;
  previewLargeImageSrc: string;
  previewLargeImageTitle: string;
  previewLinkHref: string;
  previewLinkOpen: boolean;
  previewTableCols: number;
  previewTableHeaderColor: string;
  previewTableHeaderPresets: ColorPresetOption[];
  previewTableOpen: boolean;
  previewTableRows: number;
  previewTableThemeGradient: string;
};

export type ArticleComposerPanelProps = {
  beforeUpload: BeforeUploadHandler;
  clearFiles: () => unknown;
  creatingBlankDraft: boolean;
  creationModeEntries: CreationModeEntryTuple[];
  fileList: UploadListItem[];
  filteredTemplateOptions: SelectOption[];
  form: ArticleFormState;
  hotspotSelectOptions: SelectOption[];
  selectedTemplateCategory: string;
  submitting: boolean;
  tailRiskModeOptions: SelectOption[];
  templateCategoryOptions: SelectOption[];
  wordCountOptions: WordCountOption[];
};

export type ScoreColorRgb = {
  b: number;
  g: number;
  r: number;
};

export type WriterReduceEvent = AiReduceDropdownEvent;

export type ArticleWriterRuntimeAction = {
  bivarianceHack(...args: unknown[]): unknown;
}["bivarianceHack"];

export type ArticleWriterViewActionName =
  | "applyPreviewHighlightColor"
  | "applyPreviewListStyle"
  | "applyPreviewTextColor"
  | "backToComposer"
  | "beforeUpload"
  | "beginPreviewToolbarSelectInteraction"
  | "cancelAiReduction"
  | "cancelStream"
  | "cancelStreamQualityScore"
  | "chooseLocalPreviewImage"
  | "choosePlanImageReplacementFile"
  | "clearFiles"
  | "clearTemplateAssetDragState"
  | "copyStreamArticleContent"
  | "createBlankDraft"
  | "downloadStreamArticleContent"
  | "endPreviewToolbarSelectInteraction"
  | "generatePreviewAiImage"
  | "goToPublishFromStream"
  | "handleAiReduceDropdown"
  | "handleHotspotChange"
  | "handleHotspotDropdownScroll"
  | "handlePreviewFontSizeChange"
  | "handlePreviewFrameLoad"
  | "handlePreviewHeadingChange"
  | "handleTemplateAssetDragStart"
  | "handleTemplateCategoryChange"
  | "handleTemplateChange"
  | "holdPreviewToolbarFocus"
  | "insertGeneratedPreviewImage"
  | "insertPickedPreviewTable"
  | "insertTemplateAssetComponent"
  | "openPlanImageRegenerateDialog"
  | "openPreviewToolbarPalette"
  | "openStickerCreator"
  | "openTaskDetail"
  | "pickMode"
  | "pickPreviewQuoteAccent"
  | "pickPreviewQuoteAccentEnabled"
  | "pickPreviewQuoteBackground"
  | "pickPreviewQuotePreset"
  | "pickPreviewTableHeaderColor"
  | "refreshStreamQualityScore"
  | "requestPreviewLinkHref"
  | "runPreviewAi"
  | "runPreviewToolbarCommand"
  | "saveStreamDraft"
  | "scrollPreviewToPlanComponent"
  | "scrollPreviewToPlanImage"
  | "scrollPreviewToPlanSection"
  | "submitPreviewLinkHref"
  | "submit"
  | "submitPlanImageEdit"
  | "switchPlanImageEditMode"
  | "toggleQualityOverlay"
  | "updateComposerFormField";

export type ArticleWriterViewActionMap = Partial<Record<ArticleWriterViewActionName, ArticleWriterRuntimeAction>>;

export type ArticleWriterViewActionGroupName =
  | "articleComposerActions"
  | "articleCreationFlow"
  | "hotspotSelector"
  | "planImageEditingActions"
  | "previewAiActions"
  | "previewImageActions"
  | "previewTableInsertActions"
  | "streamQualityActions"
  | "templateAssetPreviewActions"
  | "templateSelection";

export type ArticleWriterViewActionGroups = Partial<
  Record<ArticleWriterViewActionGroupName, ArticleWriterViewActionMap>
>;

export type ArticleWriterViewStateKey =
  | "creatingBlankDraft"
  | "fileList"
  | "humanizingDraft"
  | "planImageEditMode"
  | "planImageEditParagraphIndex"
  | "planImageEditPrompt"
  | "planImageEditSectionIndex"
  | "planImageEditWidthPercent"
  | "planImageRegenerateLoading"
  | "planImageRegenerateOpen"
  | "planImageRegenerateTarget"
  | "planImageReplacementFile"
  | "planImageReplacementName"
  | "planImageReplacementPreviewUrl"
  | "planImageUploadLoading"
  | "postReduceQualityRefreshing"
  | "previewAiInstruction"
  | "previewAiMode"
  | "previewAiLoading"
  | "previewAiOpen"
  | "previewAiSelectedText"
  | "previewCustomHighlightColor"
  | "previewCustomQuoteAccentColor"
  | "previewCustomQuoteBgColor"
  | "previewCustomTableHeaderColor"
  | "previewCustomTextColor"
  | "previewImageAlt"
  | "previewImageLoading"
  | "previewImageOpen"
  | "previewImagePreviewName"
  | "previewImagePreviewUrl"
  | "previewImagePrompt"
  | "previewImageUploading"
  | "previewLargeImageAlt"
  | "previewLargeImageOpen"
  | "previewLargeImageSrc"
  | "previewLinkHref"
  | "previewLinkOpen"
  | "previewQuoteAccentEnabled"
  | "previewTableCols"
  | "previewTableHeaderColor"
  | "previewTableOpen"
  | "previewTableRows"
  | "previewToolbarBlockValue"
  | "previewToolbarFontSizeValue"
  | "previewToolbarPalette"
  | "publishingFromStream"
  | "qualityChecking"
  | "qualityOverlayEnabled"
  | "streamEditorRenderVersion"
  | "streamSaving"
  | "submitting";

export type ArticleWriterViewStateRefs = Record<ArticleWriterViewStateKey, Ref<unknown>>;

export type ArticleWriterViewDerivedKey =
  | "articleCreationModeEntries"
  | "blankPreviewDoc"
  | "currentTemplateAssetError"
  | "currentTemplateAssetLoading"
  | "currentTemplateDisplayPack"
  | "currentWritingModeLabel"
  | "filteredTemplateOptions"
  | "hotspotSelectOptions"
  | "isManualDraft"
  | "manualDraftOutlineItems"
  | "previewAiTitle"
  | "previewBlockFormatOptions"
  | "previewCardTitle"
  | "previewFrameBootDoc"
  | "previewHighlightPresets"
  | "previewInlineEditEnabled"
  | "previewListStyleOptions"
  | "previewQuoteBgPresetOptions"
  | "previewTableHeaderPresets"
  | "previewTableThemeGradient"
  | "previewTextColorPresets"
  | "previewToolbarFontSizeOptions"
  | "previewToolbarVisible"
  | "selectedTemplateCategory"
  | "selectedTemplateThemeColors"
  | "selectedWordCountLabel"
  | "showStreamSteps"
  | "showTemplateAssetPalette"
  | "streamContentPlan"
  | "streamContentPlanComponentItems"
  | "streamContentPlanComponentPlan"
  | "streamContentPlanHighlights"
  | "streamContentPlanImageItems"
  | "streamContentPlanSections"
  | "streamContentPlanVisualPlan"
  | "streamDisplayTitle"
  | "streamEditorCardTitle"
  | "streamEditorMaskVisible"
  | "streamEditorReady"
  | "streamHasScore"
  | "streamHumanizeDisabled"
  | "streamPreviewDisplayState"
  | "streamQualityCaption"
  | "streamQualityCheckDisabled"
  | "streamQualityDistribution"
  | "streamQualityHasDistribution"
  | "streamQualityHumanizer"
  | "streamQualityParagraphs"
  | "streamQualityPercent"
  | "streamQualityStale"
  | "streamScoreKicker"
  | "streamScoreTone"
  | "streamSaveInlineLabel"
  | "streamWaitingFirstToken"
  | "streamWordCount"
  | "templateAssetPaletteHint"
  | "templateCategoryOptions"
  | "useComposedTemplatePreview"
  | "visibleStreamStages";

export type ArticleWriterViewDerivedState = Partial<Record<ArticleWriterViewDerivedKey, unknown>>;

export type ArticleWriterViewDerivedGroupName =
  | "articleCreationDerivedState"
  | "previewToolbarOptions"
  | "streamDocumentState"
  | "streamEditorLabels"
  | "streamPlanState"
  | "streamPreviewDisplayState"
  | "streamQualityState"
  | "templateAssetLibrary"
  | "templateSelection";

export type ArticleWriterViewDerivedStateGroups = Partial<
  Record<ArticleWriterViewDerivedGroupName, ArticleWriterViewDerivedState>
> &
  Pick<ArticleWriterViewDerivedState, "articleCreationModeEntries" | "hotspotSelectOptions" | "previewAiTitle">;

export type ArticleWriterViewConstants = {
  aiReduceTierOptions?: MenuOption[] | undefined;
  tailRiskModeOptions?: SelectOption[] | undefined;
  wechatWritingTips?: WritingTipItem[] | undefined;
  wordCountOptions?: WordCountOption[] | undefined;
};

export type ArticleWriterViewHelpers = Partial<
  Record<
    "contentPlanImagePositionLabel" | "currentPlanImageDraft" | "planImageTitle" | "setPreviewFrame" | "stepClass",
    ArticleWriterRuntimeAction
  >
>;

export interface ArticleWriterViewFormState extends Partial<ArticleFormState>, ArticleRuntimeRecord {}

export interface ArticleWriterViewStreamState extends Partial<ArticleStreamState>, ArticleRuntimeRecord {}

export type ArticleWriterViewBindingOptions = {
  actions?: ArticleWriterViewActionMap | undefined;
  constants?: ArticleWriterViewConstants | undefined;
  derived?: ArticleWriterViewDerivedState | undefined;
  form?: ArticleWriterViewFormState | undefined;
  helpers?: ArticleWriterViewHelpers | undefined;
  state?: ArticleWriterViewStateRefs | undefined;
  stream?: ArticleWriterViewStreamState | undefined;
};
