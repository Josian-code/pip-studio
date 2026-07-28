import { useTemplateAssetPreviewActions } from "./useTemplateAssetRuntime";
import type { TemplateAssetPreviewActionOptions } from "./useTemplateAssetRuntime";

type RefLike<T = unknown> = {
  value: T;
};

interface TemplateAssetPreviewBlockOptions {
  [key: string]: unknown;
  apply?: boolean | undefined;
  nodeKey?: string | undefined;
}

type PreviewActiveHoverStateLike = {
  setActivePreviewBlock: ((index: number, options?: TemplateAssetPreviewBlockOptions) => void) | undefined;
};

type PreviewBridgeLike = {
  inlineEditNode?: unknown | undefined;
};

type PreviewInlineRefreshLike = {
  setCommitLockUntil: (timestamp: number) => void;
};

type TemplateAssetPreviewBaseOptions = TemplateAssetPreviewActionOptions;

type NewArticleTemplateAssetPreviewActionsBridgeOptions = Omit<
  TemplateAssetPreviewBaseOptions,
  "getInlineEditNode" | "isEditorReady" | "setActivePreviewBlock" | "setInlineCommitLockUntil"
> & {
  previewActiveHoverState: PreviewActiveHoverStateLike;
  previewBridge: PreviewBridgeLike;
  previewInlineRefresh: PreviewInlineRefreshLike;
  streamEditorReady: RefLike;
};

export function useNewArticleTemplateAssetPreviewActionsBridge(
  options: NewArticleTemplateAssetPreviewActionsBridgeOptions
) {
  const {
    activePreviewDeleteBlockCount,
    applyActivePreviewBlock,
    capturePreviewInsertTargetIndex,
    clearInlinePreviewEditing,
    clearPreviewDropIndicator,
    commitInlinePreviewEdit,
    getStreamEditorScrollMetrics,
    notify,
    previewActiveHoverState,
    previewBridge,
    previewInlineRefresh,
    rememberPreviewHistoryBaseline,
    schedulePreviewRefresh,
    schedulePreviewRefreshAfterInlineCommit,
    setShouldAutoScroll,
    stream,
    streamEditorReady,
    syncPreviewToEditorPosition,
  } = options;
  const templateAssetPreviewActions = useTemplateAssetPreviewActions({
    stream,
    isEditorReady: () => Boolean(streamEditorReady.value),
    getInlineEditNode: () => previewBridge.inlineEditNode,
    capturePreviewInsertTargetIndex,
    activePreviewDeleteBlockCount,
    clearPreviewDropIndicator,
    clearInlinePreviewEditing,
    commitInlinePreviewEdit,
    rememberPreviewHistoryBaseline,
    setInlineCommitLockUntil: (value) => previewInlineRefresh.setCommitLockUntil(value),
    setActivePreviewBlock: (index, actionOptions = {}) => {
      previewActiveHoverState.setActivePreviewBlock?.(index, { ...actionOptions, nodeKey: "", apply: false });
    },
    setShouldAutoScroll,
    schedulePreviewRefresh,
    schedulePreviewRefreshAfterInlineCommit,
    applyActivePreviewBlock,
    syncPreviewToEditorPosition,
    getStreamEditorScrollMetrics,
    notify,
  });
  const { clearTemplateAssetDragState, insertTemplateAssetHtmlIntoSource, previewDragPayload } =
    templateAssetPreviewActions;

  return {
    clearTemplateAssetDragState,
    insertTemplateAssetHtmlIntoSource,
    previewDragPayload,
    templateAssetPreviewActions,
  };
}
