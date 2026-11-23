import type { RouteLocationNormalizedLoaded } from "vue-router";

import { isAssetTemplateKind } from "../../lib/templateAssetKind";
import { useNewArticleRouteState } from "./useNewArticleRouteState";
import { type PreviewToolbarOptionsOptions, usePreviewToolbarOptions } from "./usePreviewToolbarRuntime";
import { type StreamPlanStateOptions, useStreamPlanState } from "./useStreamUiRuntime";
import { type TemplateSelectionOptions, useTemplateSelection } from "./useTemplateAssetRuntime";

type NewArticlePlanningTemplateBridgeOptions = TemplateSelectionOptions &
  StreamPlanStateOptions & {
    previewToolbarFontSizeValue?: PreviewToolbarOptionsOptions["previewToolbarFontSizeValue"] | undefined;
    route: RouteLocationNormalizedLoaded;
  };

export function useNewArticlePlanningTemplateBridge(options: NewArticlePlanningTemplateBridgeOptions) {
  const { form, payload, previewToolbarFontSizeValue, route, stream } = options;
  const { articleCreationModeEntries, editingArticleId, isEditingDraft, modeCopy } = useNewArticleRouteState(route);
  const streamPlanState = useStreamPlanState({
    outlineSource: options.outlineSource,
    stream,
    form,
    editingArticleId,
    modeCopy,
  });
  const templateSelection = useTemplateSelection({
    payload,
    form,
    stream,
    isAssetTemplateKind,
  });
  const previewToolbarOptions = usePreviewToolbarOptions({
    previewToolbarFontSizeValue,
    selectedTemplateThemeColors: templateSelection.selectedTemplateThemeColors,
    getPreviewDoc: () => stream?.previewDoc || "",
  });
  const {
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
  } = streamPlanState;
  const {
    ensureTemplateSelection,
    filteredTemplateOptions,
    handleTemplateCategoryChange,
    handleTemplateChange,
    selectedTemplateCategory,
    selectedTemplateOption,
    selectedTemplateThemeColors,
    templateCategoryOptions,
    templateOptions,
  } = templateSelection;
  const {
    previewBlockFormatOptions,
    previewFontSizeOptions,
    previewHeadingTags,
    previewHighlightPresets,
    previewListStyleOptions,
    previewQuoteBgPresetOptions,
    previewQuoteThemeDefaults,
    previewTableHeaderPresets,
    previewTableThemeGradient,
    previewTextColorPresets,
    previewToolbarFontSizeOptions,
  } = previewToolbarOptions;

  return {
    articleCreationModeEntries,
    currentWritingModeLabel,
    editingArticleId,
    ensureTemplateSelection,
    filteredTemplateOptions,
    handleTemplateCategoryChange,
    handleTemplateChange,
    isEditingDraft,
    isManualDraft,
    manualDraftOutlineItems,
    previewBlockFormatOptions,
    previewFontSizeOptions,
    previewHeadingTags,
    previewHighlightPresets,
    previewListStyleOptions,
    previewQuoteBgPresetOptions,
    previewQuoteThemeDefaults,
    previewTableHeaderPresets,
    previewTableThemeGradient,
    previewTextColorPresets,
    previewToolbarOptions,
    previewToolbarFontSizeOptions,
    selectedTemplateCategory,
    selectedTemplateOption,
    selectedTemplateThemeColors,
    showStreamSteps,
    streamContentPlan,
    streamContentPlanComponentItems,
    streamContentPlanComponentPlan,
    streamContentPlanHighlights,
    streamContentPlanImageItems,
    streamContentPlanSections,
    streamContentPlanSummaryPoints,
    streamContentPlanVisualPlan,
    streamPlanState,
    templateCategoryOptions,
    templateOptions,
    templateSelection,
    visibleStreamStages,
  };
}
