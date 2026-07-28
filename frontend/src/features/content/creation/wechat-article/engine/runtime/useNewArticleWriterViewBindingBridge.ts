import { AI_REDUCE_TIER_OPTIONS, TAIL_RISK_MODE_OPTIONS, WORD_COUNT_OPTIONS } from "../../config";
import { contentPlanImagePositionLabel } from "../../lib/contentPlan";
import { WECHAT_WRITING_TIPS } from "../../lib/manualOutline";
import { planImageTitle } from "../../lib/previewImages";
import type {
  ArticleWriterViewActionGroups,
  ArticleWriterViewActionMap,
  ArticleWriterViewBindingOptions,
  ArticleWriterViewDerivedState,
  ArticleWriterViewDerivedStateGroups,
  ArticleWriterViewHelpers,
  ArticleWriterViewStateRefs,
} from "../../types/articleWriterViewTypes";
import { useArticleWriterViewBindings } from "./useArticleWriterViewBindings";

type WriterViewBindingBridgeOptions = {
  actionGroups?: Record<string, Record<string, unknown> | undefined>;
  actions?: Record<string, unknown> | undefined;
  derivedState?: ArticleWriterViewDerivedStateGroups | undefined;
  form?: ArticleWriterViewBindingOptions["form"] | undefined;
  helpers?: ArticleWriterViewHelpers | undefined;
  runtimeState?: Partial<ArticleWriterViewStateRefs> | undefined;
  stream?: ArticleWriterViewBindingOptions["stream"] | undefined;
  writerPreviewUiState?: Partial<ArticleWriterViewStateRefs> | undefined;
};

export function useNewArticleWriterViewBindingBridge(options: WriterViewBindingBridgeOptions) {
  const actionGroups = options.actionGroups || {};
  const actions = options.actions || {};
  const derivedState = options.derivedState || {};
  const helpers = options.helpers || {};
  const runtimeState = options.runtimeState || {};
  const writerPreviewUiState = options.writerPreviewUiState || {};
  const form = options.form;
  const stream = options.stream;

  return useArticleWriterViewBindings({
    stream,
    form,
    state: {
      ...writerPreviewUiState,
      ...runtimeState,
    } as ArticleWriterViewStateRefs,
    derived: {
      ...(derivedState.articleCreationDerivedState as ArticleWriterViewDerivedState),
      ...(derivedState.streamPlanState as ArticleWriterViewDerivedState),
      ...(derivedState.templateSelection as ArticleWriterViewDerivedState),
      ...(derivedState.previewToolbarOptions as ArticleWriterViewDerivedState),
      ...(derivedState.streamPreviewDisplayState as ArticleWriterViewDerivedState),
      ...(derivedState.templateAssetLibrary as ArticleWriterViewDerivedState),
      ...(derivedState.streamDocumentState as ArticleWriterViewDerivedState),
      ...(derivedState.streamQualityState as ArticleWriterViewDerivedState),
      ...(derivedState.streamEditorLabels as ArticleWriterViewDerivedState),
      articleCreationModeEntries: derivedState.articleCreationModeEntries,
      hotspotSelectOptions: derivedState.hotspotSelectOptions,
      previewAiTitle: derivedState.previewAiTitle,
    },
    constants: {
      aiReduceTierOptions: AI_REDUCE_TIER_OPTIONS,
      wordCountOptions: WORD_COUNT_OPTIONS,
      tailRiskModeOptions: TAIL_RISK_MODE_OPTIONS,
      wechatWritingTips: WECHAT_WRITING_TIPS,
    },
    helpers: {
      ...helpers,
      planImageTitle,
      contentPlanImagePositionLabel,
    } as ArticleWriterViewHelpers,
    actions: {
      ...(actionGroups["hotspotSelector"] as ArticleWriterViewActionMap),
      ...(actionGroups["templateSelection"] as ArticleWriterViewActionMap),
      ...(actionGroups["articleComposerActions"] as ArticleWriterViewActionMap),
      ...(actionGroups["streamQualityActions"] as ArticleWriterViewActionMap),
      ...(actionGroups["articleCreationFlow"] as ArticleWriterViewActionMap),
      ...(actionGroups["templateAssetPreviewActions"] as ArticleWriterViewActionMap),
      ...(actionGroups["planImageEditingActions"] as ArticleWriterViewActionMap),
      ...(actionGroups["previewImageActions"] as ArticleWriterViewActionMap),
      ...(actionGroups["previewAiActions"] as ArticleWriterViewActionMap),
      ...(actionGroups["previewTableInsertActions"] as ArticleWriterViewActionMap),
      ...actions,
    } as ArticleWriterViewActionMap,
  });
}
