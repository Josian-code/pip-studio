import {
  applyPreviewActiveClass,
  applyPreviewHoverClass,
  previewInteractiveTargetFromEvent,
  resolvePreviewInteractiveNode,
  stripPreviewTransientState,
} from "./previewDomState";

type PreviewActiveHoverStateOptions = {
  getInlineEditNode?: (() => unknown) | undefined;
  getInteractiveSelector?: (() => string) | undefined;
  getNodeIndex?: ((node: unknown) => unknown) | undefined;
  getNodeKey?: ((node: unknown) => string) | undefined;
  getPreviewDocument?: (() => Document | null) | undefined;
  resolveNode?: ((node: Element | null) => unknown) | undefined;
};

type PreviewStateApplyOptions = {
  apply?: boolean | undefined;
  nodeKey?: string | undefined;
  pointerActive?: boolean | undefined;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

function normalizeIndex(index: unknown): number | null {
  if (index === null || index === undefined) return null;
  const numericIndex = Number(index);
  return Number.isFinite(numericIndex) ? numericIndex : null;
}

export function usePreviewEditorActiveHoverState(options: PreviewActiveHoverStateOptions = {}) {
  const getPreviewDocument = options.getPreviewDocument || (() => null);
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getInteractiveSelector = options.getInteractiveSelector || (() => "");
  const resolveNode = options.resolveNode || ((node) => node);
  const getNodeIndex = options.getNodeIndex || (() => null);
  const getNodeKey = options.getNodeKey || (() => "");

  let activeBlockIndex: number | null = null;
  let activeNodeKey = "";
  let activePointerActive = false;
  let hoverNodeKey = "";
  let hoverPointerActive = false;
  let selectedImageOnlyIndex: number | null = null;

  function getActiveBlockIndex() {
    return activeBlockIndex;
  }

  function getActiveNodeKey() {
    return activeNodeKey;
  }

  function getSelectedImageOnlyIndex() {
    return selectedImageOnlyIndex;
  }

  function setSelectedImageOnlyIndex(index: unknown) {
    selectedImageOnlyIndex = normalizeIndex(index);
    return selectedImageOnlyIndex;
  }

  function applyActivePreviewBlock(doc = getPreviewDocument()) {
    applyPreviewActiveClass(doc, {
      interactiveSelector: getInteractiveSelector(),
      resolveNode,
      nodeKey: getNodeKey,
      nodeIndex: getNodeIndex,
      pointerActive: activePointerActive,
      activeNodeKey,
      activeBlockIndex,
    });
  }

  function applyHoverPreviewBlock(doc = getPreviewDocument()) {
    applyPreviewHoverClass(doc, {
      interactiveSelector: getInteractiveSelector(),
      resolveNode,
      nodeKey: getNodeKey,
      pointerActive: hoverPointerActive,
      hoverNodeKey,
    });
  }

  function setActivePreviewBlock(index: unknown, stateOptions: PreviewStateApplyOptions = {}) {
    activeBlockIndex = normalizeIndex(index);
    activeNodeKey = stateOptions.nodeKey || "";
    activePointerActive = Boolean(stateOptions.pointerActive);
    if (stateOptions.apply !== false) {
      applyActivePreviewBlock();
    }
    return activeBlockIndex;
  }

  function clearActivePreviewBlock(stateOptions: PreviewStateApplyOptions = {}) {
    activeBlockIndex = null;
    activeNodeKey = "";
    activePointerActive = false;
    if (stateOptions.apply !== false) {
      applyActivePreviewBlock();
    }
  }

  function setActivePreviewNode(node: unknown) {
    const target = resolvePreviewInteractiveNode(node, { resolveNode }) || node;
    const index = getNodeIndex(target);
    activeBlockIndex = normalizeIndex(index);
    activeNodeKey = getNodeKey(target);
    activePointerActive = Boolean(activeNodeKey || Number.isFinite(Number(activeBlockIndex)));
    applyActivePreviewBlock();
  }

  function clearActivePreviewNode() {
    activeBlockIndex = null;
    activeNodeKey = "";
    selectedImageOnlyIndex = null;
    activePointerActive = false;
    applyActivePreviewBlock();
  }

  function setHoverPreviewNode(node: unknown) {
    const target = resolvePreviewInteractiveNode(node, { resolveNode }) || node;
    const key = getNodeKey(target);
    const shouldApply = hoverNodeKey !== key || !hoverPointerActive;
    hoverNodeKey = key || "";
    hoverPointerActive = true;
    if (shouldApply) {
      applyHoverPreviewBlock();
    }
  }

  function clearHoverPreviewNode() {
    hoverPointerActive = false;
    if (!hoverNodeKey) {
      applyHoverPreviewBlock();
      return;
    }
    hoverNodeKey = "";
    applyHoverPreviewBlock();
  }

  function clearSelectionState() {
    clearHoverPreviewNode();
    clearActivePreviewNode();
  }

  function clearIdleInteractionFrames(doc = getPreviewDocument()) {
    if (!doc?.body || hoverPointerActive || activePointerActive || isDomElement(getInlineEditNode())) return;
    stripPreviewTransientState(doc.body);
    applyHoverPreviewBlock(doc);
    applyActivePreviewBlock(doc);
  }

  function resetPointerState(stateOptions: PreviewStateApplyOptions = {}) {
    activeBlockIndex = null;
    activeNodeKey = "";
    activePointerActive = false;
    selectedImageOnlyIndex = null;
    hoverNodeKey = "";
    hoverPointerActive = false;
    if (stateOptions.apply) {
      applyHoverPreviewBlock();
      applyActivePreviewBlock();
    }
  }

  function previewSourceTargetNode(event: unknown) {
    return previewInteractiveTargetFromEvent(event, {
      interactiveSelector: getInteractiveSelector(),
      resolveNode,
    });
  }

  return {
    applyActivePreviewBlock,
    applyHoverPreviewBlock,
    clearActivePreviewBlock,
    clearActivePreviewNode,
    clearHoverPreviewNode,
    clearIdleInteractionFrames,
    clearSelectionState,
    getActiveBlockIndex,
    getActiveNodeKey,
    getSelectedImageOnlyIndex,
    previewSourceTargetNode,
    resetPointerState,
    setActivePreviewBlock,
    setActivePreviewNode,
    setHoverPreviewNode,
    setSelectedImageOnlyIndex,
  };
}
