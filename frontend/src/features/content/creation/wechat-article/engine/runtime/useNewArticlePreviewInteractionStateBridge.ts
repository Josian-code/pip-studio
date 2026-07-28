import { usePreviewEditorActiveHoverState, usePreviewEditorContextMenu } from "@/features/content/rich-editor";

import { usePreviewDropIndicatorState, usePreviewIframeToolbarMount } from "./usePreviewWorkbenchRuntime";

type PreviewBridgeLike = {
  inlineEditNode?: unknown | undefined;
};

type NewArticlePreviewInteractionStateBridgeOptions = {
  closestTemplateAssetPreviewNode: (node: unknown) => unknown;
  deleteGeneratedTemplateCoverBlock: (node: Element) => unknown;
  deletePreviewBlockAtIndex: ((sourceIndex: number, options?: { blockCount?: unknown }) => unknown) | undefined;
  getPreviewDocument: () => Document | null;
  getPreviewNodeBlockCount: (node: Element) => unknown;
  getPreviewNodeIndex: (node: unknown) => unknown;
  isGeneratedTemplateCoverPreviewNode: (node: Element) => boolean;
  previewBridge: PreviewBridgeLike;
  previewInteractiveSelector: string;
  previewNodeKey: (node: unknown) => string;
  runPreviewToolbarCommand: ((command: string, value?: string) => unknown) | undefined;
};

export function useNewArticlePreviewInteractionStateBridge(options: NewArticlePreviewInteractionStateBridgeOptions) {
  const {
    closestTemplateAssetPreviewNode,
    deleteGeneratedTemplateCoverBlock,
    deletePreviewBlockAtIndex,
    getPreviewDocument,
    getPreviewNodeBlockCount,
    getPreviewNodeIndex,
    isGeneratedTemplateCoverPreviewNode,
    previewBridge,
    previewInteractiveSelector,
    previewNodeKey,
    runPreviewToolbarCommand,
  } = options;

  const previewActiveHoverState = usePreviewEditorActiveHoverState({
    getPreviewDocument,
    getInlineEditNode: () => previewBridge.inlineEditNode,
    getInteractiveSelector: () => previewInteractiveSelector,
    resolveNode: (node) => closestTemplateAssetPreviewNode(node),
    getNodeIndex: (node) => getPreviewNodeIndex(node),
    getNodeKey: (node) => previewNodeKey(node),
  });
  const {
    applyActivePreviewBlock,
    applyHoverPreviewBlock,
    clearHoverPreviewNode,
    clearIdleInteractionFrames: clearIdlePreviewInteractionFrames,
    clearSelectionState: clearPreviewSelectionState,
    previewSourceTargetNode,
    setActivePreviewNode,
    setHoverPreviewNode,
  } = previewActiveHoverState;

  const previewContextMenu = usePreviewEditorContextMenu({
    getNodeIndex: (node) => getPreviewNodeIndex(node),
    getNodeBlockCount: (node) => getPreviewNodeBlockCount(node),
    canOpenWithoutIndex: (node) => isGeneratedTemplateCoverPreviewNode(node),
    deleteNode: ({ blockCount, node, sourceIndex }) => {
      if (isGeneratedTemplateCoverPreviewNode(node) && deleteGeneratedTemplateCoverBlock(node)) {
        return true;
      }
      if (!Number.isFinite(sourceIndex)) return false;
      deletePreviewBlockAtIndex?.(sourceIndex, { blockCount });
      return true;
    },
  });
  const { clear: clearPreviewContextMenu, open: openPreviewContextMenu } = previewContextMenu;

  const previewIframeToolbarMount = usePreviewIframeToolbarMount({
    onCommand: (command, value) => runPreviewToolbarCommand?.(command, value),
  });
  const { clear: clearPreviewToolbar, ensure: ensurePreviewToolbar } = previewIframeToolbarMount;

  const previewDropIndicator = usePreviewDropIndicatorState();
  const { apply: applyPreviewDropIndicator, clear: clearPreviewDropIndicator } = previewDropIndicator;

  return {
    applyActivePreviewBlock,
    applyHoverPreviewBlock,
    applyPreviewDropIndicator,
    clearHoverPreviewNode,
    clearIdlePreviewInteractionFrames,
    clearPreviewContextMenu,
    clearPreviewDropIndicator,
    clearPreviewSelectionState,
    clearPreviewToolbar,
    ensurePreviewToolbar,
    openPreviewContextMenu,
    previewActiveHoverState,
    previewSourceTargetNode,
    setActivePreviewNode,
    setHoverPreviewNode,
  };
}
