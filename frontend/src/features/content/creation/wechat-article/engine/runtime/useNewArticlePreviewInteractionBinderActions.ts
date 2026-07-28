import { imagePlaceholderBlockFromTarget } from "../../lib/previewImages";
import { usePreviewInteractionBinder } from "./usePreviewInteractionBinder";
import type { PreviewInteractionBinderOptions } from "./usePreviewInteractionBinder";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";

interface PreviewActiveBlockUpdateOptions {
  [key: string]: unknown;
  apply?: boolean | undefined;
}

type RequiredBinderOption<K extends keyof PreviewInteractionBinderOptions> = NonNullable<
  PreviewInteractionBinderOptions[K]
>;

export type PreviewActiveHoverStateBridge = {
  clearActivePreviewBlock?: ((options?: PreviewActiveBlockUpdateOptions) => unknown) | undefined;
  getActiveBlockIndex: () => unknown;
  getActiveNodeKey: () => unknown;
  getSelectedImageOnlyIndex: () => unknown;
  resetPointerState: () => unknown;
  setActivePreviewBlock: ((index: unknown, options?: PreviewActiveBlockUpdateOptions) => unknown) | undefined;
  setSelectedImageOnlyIndex: (index: unknown) => unknown;
};

export type PreviewInteractionBinderBridgeOptions = {
  applyActivePreviewBlock: RequiredBinderOption<"applyActivePreviewBlock">;
  applyHoverPreviewBlock: RequiredBinderOption<"applyHoverPreviewBlock">;
  applyPreviewDropIndicator: RequiredBinderOption<"applyPreviewDropIndicator">;
  clearHoverPreviewNode: RequiredBinderOption<"clearHoverPreviewNode">;
  clearIdlePreviewInteractionFrames: RequiredBinderOption<"clearIdlePreviewInteractionFrames">;
  clearInlinePreviewEditing: RequiredBinderOption<"clearInlinePreviewEditing">;
  clearPreviewContextMenu: RequiredBinderOption<"clearPreviewContextMenu">;
  clearPreviewDropIndicator: RequiredBinderOption<"clearPreviewDropIndicator">;
  clearPreviewImageResizeControls: RequiredBinderOption<"clearPreviewImageResizeControls">;
  clearPreviewInteractions: RequiredBinderOption<"clearPreviewInteractions">;
  clearPreviewMoveBlockState: RequiredBinderOption<"clearPreviewMoveBlockState">;
  clearPreviewSelectionState: RequiredBinderOption<"clearPreviewSelectionState">;
  clearTemplateAssetDragState: RequiredBinderOption<"clearTemplateAssetDragState">;
  closestTemplateAssetPreviewNode: RequiredBinderOption<"closestTemplateAssetPreviewNode">;
  commitInlinePreviewEdit: RequiredBinderOption<"commitInlinePreviewEdit">;
  deleteActivePreviewBlock: RequiredBinderOption<"deleteActivePreviewBlock">;
  deletePreviewImageOnlyAtIndex: RequiredBinderOption<"deletePreviewImageOnlyAtIndex">;
  ensureInlineImageRetryButtons: RequiredBinderOption<"ensureInlineImageRetryButtons">;
  ensurePreviewInteractionStyle: RequiredBinderOption<"ensurePreviewInteractionStyle">;
  ensurePreviewMovableImageBlocks: RequiredBinderOption<"ensurePreviewMovableImageBlocks">;
  focusEditorBlockFromPreview: RequiredBinderOption<"focusEditorBlockFromPreview">;
  handleWorkbenchShortcut: RequiredBinderOption<"handleWorkbenchShortcut">;
  insertTemplateAssetHtmlIntoSource: RequiredBinderOption<"insertTemplateAssetHtmlIntoSource">;
  isInlineEditEnabled: RequiredBinderOption<"isInlineEditEnabled">;
  isPreviewOnlyWorkbench: RequiredBinderOption<"isPreviewOnlyWorkbench">;
  isStreamEditorReady: RequiredBinderOption<"isStreamEditorReady">;
  movePreviewImageBlock: RequiredBinderOption<"movePreviewImageBlock">;
  openPreviewContextMenu: RequiredBinderOption<"openPreviewContextMenu">;
  openPreviewImagePlaceholderDialog: RequiredBinderOption<"openPreviewImagePlaceholderDialog">;
  openPreviewLargeImageDialog: RequiredBinderOption<"openPreviewLargeImageDialog">;
  previewActions: Pick<PreviewActionBridge, "interactionBinder">;
  previewActiveHoverState: PreviewActiveHoverStateBridge;
  previewBridge: { inlineEditNode?: unknown } | undefined;
  previewDragPayload: RequiredBinderOption<"previewDragPayload">;
  previewDropTargetInfo: RequiredBinderOption<"previewDropTargetInfo">;
  previewInlineEditableSelector: string;
  previewInteractiveSelector: string;
  previewInteractionBindingState: NonNullable<PreviewInteractionBinderOptions["state"]>;
  previewMoveBlockPayload: RequiredBinderOption<"previewMoveBlockPayload">;
  previewSourceTargetNode: RequiredBinderOption<"previewSourceTargetNode">;
  rememberPreviewInlineSelection: RequiredBinderOption<"rememberPreviewInlineSelection">;
  retryInlineImageGeneration: RequiredBinderOption<"retryInlineImageGeneration">;
  setActivePreviewNode: RequiredBinderOption<"setActivePreviewNode">;
  setHoverPreviewNode: RequiredBinderOption<"setHoverPreviewNode">;
  shouldShowTemplateAssetPalette: RequiredBinderOption<"shouldShowTemplateAssetPalette">;
  startInlinePreviewEditing: RequiredBinderOption<"startInlinePreviewEditing">;
  startPreviewMoveBlockDrag: RequiredBinderOption<"startPreviewMoveBlockDrag">;
  syncPreviewToolbarBlockValue: RequiredBinderOption<"syncPreviewToolbarBlockValue">;
};

export function useNewArticlePreviewInteractionBinderActions(options: PreviewInteractionBinderBridgeOptions) {
  const {
    applyActivePreviewBlock,
    applyHoverPreviewBlock,
    applyPreviewDropIndicator,
    clearHoverPreviewNode,
    clearIdlePreviewInteractionFrames,
    clearInlinePreviewEditing,
    clearPreviewContextMenu,
    clearPreviewDropIndicator,
    clearPreviewImageResizeControls,
    clearPreviewInteractions,
    clearPreviewMoveBlockState,
    clearPreviewSelectionState,
    clearTemplateAssetDragState,
    closestTemplateAssetPreviewNode,
    commitInlinePreviewEdit,
    deleteActivePreviewBlock,
    deletePreviewImageOnlyAtIndex,
    ensureInlineImageRetryButtons,
    ensurePreviewInteractionStyle,
    ensurePreviewMovableImageBlocks,
    focusEditorBlockFromPreview,
    handleWorkbenchShortcut,
    insertTemplateAssetHtmlIntoSource,
    isInlineEditEnabled,
    isPreviewOnlyWorkbench,
    isStreamEditorReady,
    movePreviewImageBlock,
    openPreviewContextMenu,
    openPreviewImagePlaceholderDialog,
    openPreviewLargeImageDialog,
    previewActions,
    previewActiveHoverState,
    previewBridge = {},
    previewDragPayload,
    previewDropTargetInfo,
    previewInlineEditableSelector,
    previewInteractiveSelector,
    previewInteractionBindingState,
    previewMoveBlockPayload,
    previewSourceTargetNode,
    rememberPreviewInlineSelection,
    retryInlineImageGeneration,
    setActivePreviewNode,
    setHoverPreviewNode,
    shouldShowTemplateAssetPalette,
    startInlinePreviewEditing,
    startPreviewMoveBlockDrag,
    syncPreviewToolbarBlockValue,
  } = options;

  previewActions.interactionBinder = usePreviewInteractionBinder({
    state: previewInteractionBindingState,
    getInlineEditNode: () => previewBridge.inlineEditNode,
    getActiveBlockIndex: () => previewActiveHoverState.getActiveBlockIndex(),
    getActiveNodeKey: () => previewActiveHoverState.getActiveNodeKey(),
    getSelectedImageOnlyIndex: () => previewActiveHoverState.getSelectedImageOnlyIndex(),
    setSelectedImageOnlyIndex: (index) => previewActiveHoverState.setSelectedImageOnlyIndex(index),
    getInteractiveSelector: () => previewInteractiveSelector,
    getInlineEditableSelector: () => previewInlineEditableSelector,
    isInlineEditEnabled,
    isPreviewOnlyWorkbench,
    isStreamEditorReady,
    shouldShowTemplateAssetPalette,
    closestTemplateAssetPreviewNode,
    imagePlaceholderBlockFromTarget: (target) => imagePlaceholderBlockFromTarget(target),
    clearPreviewInteractions,
    clearInlinePreviewEditing,
    resetPreviewPointerState: () => previewActiveHoverState.resetPointerState(),
    ensurePreviewInteractionStyle,
    ensureInlineImageRetryButtons,
    ensurePreviewMovableImageBlocks,
    retryInlineImageGeneration,
    clearPreviewContextMenu,
    clearPreviewImageResizeControls,
    commitInlinePreviewEdit,
    clearPreviewSelectionState,
    openPreviewImagePlaceholderDialog,
    setActivePreviewNode,
    openPreviewLargeImageDialog,
    startInlinePreviewEditing,
    focusEditorBlockFromPreview,
    syncPreviewToolbarBlockValue,
    previewSourceTargetNode,
    openPreviewContextMenu,
    setHoverPreviewNode,
    clearHoverPreviewNode,
    startPreviewMoveBlockDrag,
    previewMoveBlockPayload,
    previewDragPayload,
    previewDropTargetInfo,
    setActivePreviewBlockState: (index, activeOptions = {}) => {
      previewActiveHoverState.setActivePreviewBlock?.(index, { ...activeOptions, apply: false });
    },
    applyActivePreviewBlock,
    applyHoverPreviewBlock,
    applyPreviewDropIndicator,
    clearPreviewDropIndicator,
    movePreviewImageBlock,
    clearPreviewMoveBlockState,
    insertTemplateAssetHtmlIntoSource,
    clearTemplateAssetDragState,
    handleWorkbenchShortcut,
    deletePreviewImageOnlyAtIndex,
    deleteActivePreviewBlock,
    rememberPreviewInlineSelection,
    clearIdlePreviewInteractionFrames,
  });
}
