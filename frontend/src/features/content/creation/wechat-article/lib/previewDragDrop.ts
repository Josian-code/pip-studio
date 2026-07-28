import { shortcutTargetElement } from "./previewEvents";

export const TEMPLATE_COMPONENT_DRAG_MIME = "application/x-pip-template-component";
export const MOVE_BLOCK_DRAG_MIME = "application/x-pip-preview-move-block";

export type PreviewDragEventLike = {
  dataTransfer?: {
    getData?: ((mimeType: string) => string) | undefined;
  } | null;
};

type PreviewPointerEventLike = PreviewDragEventLike & {
  target?: unknown | undefined;
  clientX: number;
  clientY: number;
};

export type PreviewIndexedNode = {
  node: Element;
  index: number;
};

type PreviewDropIndicatorState = {
  targetNode?: unknown | undefined;
};

export type PreviewDropTargetOptions = {
  doc?: Document | null | undefined;
  indexedNodes?: PreviewIndexedNode[] | undefined;
  interactiveSelector?: string | undefined;
  closestAtomicNode?: ((node: Element | null) => Element | null) | undefined;
  activeIndex?: unknown | undefined;
  findNodeForBlock?: ((index: unknown) => Element | null) | undefined;
  getNodeBlockCount?: ((node: Element) => number) | undefined;
};

type PreviewDropPlacement = "before" | "after";

type PreviewDropTargetInfo = {
  targetIndex: number | null;
  targetBlockCount: number;
  placement: PreviewDropPlacement;
  targetNode: Element | null;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

function closestFromTarget(target: unknown, selector: string): Element | null {
  const candidate = target as { closest?: (selector: string) => Element | null } | null | undefined;
  return typeof candidate?.closest === "function" ? candidate.closest(selector) : null;
}

function previewNodeIndex(node: Element): number | null {
  const sourceIndex = Number(node?.getAttribute?.("data-preview-source-index"));
  if (Number.isFinite(sourceIndex)) return sourceIndex;
  const blockIndex = Number(node?.getAttribute?.("data-preview-block-index"));
  return Number.isFinite(blockIndex) ? blockIndex : null;
}

function previewNodeBlockCount(node: Element): number {
  const sourceCount = Number(node?.getAttribute?.("data-preview-source-count"));
  if (Number.isFinite(sourceCount) && sourceCount > 0) return sourceCount;
  const blockCount = Number(node?.getAttribute?.("data-preview-block-count"));
  return Number.isFinite(blockCount) && blockCount > 0 ? blockCount : 1;
}

function parsedDragPayload(
  event: PreviewDragEventLike | null | undefined,
  mimeType: string,
  fallback: unknown = null
): unknown {
  const raw = event?.dataTransfer?.getData?.(mimeType) || "";
  if (!raw) return fallback;
  try {
    return JSON.parse(raw);
  } catch {
    return fallback;
  }
}

export function previewDragPayload(event: PreviewDragEventLike | null | undefined, fallback: unknown = null): unknown {
  return parsedDragPayload(event, TEMPLATE_COMPONENT_DRAG_MIME, fallback);
}

export function previewMoveBlockPayload(
  event: PreviewDragEventLike | null | undefined,
  fallback: unknown = null
): unknown {
  return parsedDragPayload(event, MOVE_BLOCK_DRAG_MIME, fallback);
}

export function clearPreviewDropIndicatorState(state: PreviewDropIndicatorState | null | undefined): null {
  if (isDomElement(state?.targetNode)) {
    state.targetNode.classList.remove("is-preview-drop-before", "is-preview-drop-after");
  }
  return null;
}

export function applyPreviewDropIndicatorState(
  state: PreviewDropIndicatorState | null | undefined,
  targetNode: unknown,
  placement: unknown = "after"
): { targetNode: Element; placement: PreviewDropPlacement } | null {
  clearPreviewDropIndicatorState(state);
  if (!isDomElement(targetNode)) return null;
  const nextPlacement = placement === "before" ? "before" : "after";
  targetNode.classList.add(nextPlacement === "before" ? "is-preview-drop-before" : "is-preview-drop-after");
  return {
    targetNode,
    placement: nextPlacement,
  };
}

export function previewMoveBlockNodeFromTarget(target: unknown): Element | null {
  const candidate = shortcutTargetElement(target);
  const imageHandle =
    candidate?.closest?.('[data-preview-image-drag-handle="1"]') ||
    (candidate?.tagName?.toLowerCase?.() === "img" ? candidate : null);
  const block = imageHandle?.closest?.('[data-preview-movable-image="1"]') || null;
  if (!isDomElement(block) || !block.querySelector?.("img")) return null;
  return Number.isFinite(Number(previewNodeIndex(block))) ? block : null;
}

export function previewDropTargetInfo(
  event: PreviewPointerEventLike,
  options: PreviewDropTargetOptions = {}
): PreviewDropTargetInfo {
  const doc = options.doc || null;
  const indexedNodes = options.indexedNodes || [];
  const firstTarget = indexedNodes[0] || null;
  const fallbackTarget = indexedNodes[indexedNodes.length - 1] || null;
  const interactiveSelector = options.interactiveSelector || "[data-preview-source-index], [data-preview-block-index]";
  const rawTarget = closestFromTarget(event.target, interactiveSelector);
  const pointerTarget =
    rawTarget ||
    (typeof doc?.elementFromPoint === "function"
      ? doc.elementFromPoint(event.clientX, event.clientY)?.closest?.(interactiveSelector) || null
      : null);
  const atomicPointerTarget = options.closestAtomicNode?.(pointerTarget) || pointerTarget;

  const pointerY = Number(event.clientY || 0);
  const nearestTarget =
    !atomicPointerTarget && indexedNodes.length
      ? indexedNodes.find((item) => item.node.getBoundingClientRect().bottom >= pointerY) || fallbackTarget
      : null;
  const targetNode = atomicPointerTarget || nearestTarget?.node || null;
  const sourceIndex = Number(targetNode?.getAttribute?.("data-preview-source-index"));
  const blockIndex = Number(targetNode?.getAttribute?.("data-preview-block-index"));
  const activeIndex = options.activeIndex;
  const targetIndex = Number.isFinite(sourceIndex)
    ? sourceIndex
    : Number.isFinite(blockIndex)
      ? blockIndex
      : Number.isFinite(Number(activeIndex))
        ? Number(activeIndex)
        : (fallbackTarget?.index ?? null);

  const resolvedNode =
    targetNode ||
    (Number.isFinite(Number(targetIndex)) ? options.findNodeForBlock?.(targetIndex) : null) ||
    fallbackTarget?.node ||
    null;

  if (!Number.isFinite(Number(targetIndex))) {
    return {
      targetIndex: null,
      targetBlockCount: 1,
      placement: "after",
      targetNode: null,
    };
  }

  if (!isDomElement(resolvedNode)) {
    return {
      targetIndex: Number(targetIndex),
      targetBlockCount: 1,
      placement: "after",
      targetNode: null,
    };
  }

  const rect = resolvedNode.getBoundingClientRect();
  const midpoint = rect.top + rect.height / 2;
  const placement =
    firstTarget && resolvedNode === firstTarget.node && pointerY <= midpoint
      ? "before"
      : pointerY <= midpoint
        ? "before"
        : "after";
  return {
    targetIndex: Number(targetIndex),
    targetBlockCount: options.getNodeBlockCount?.(resolvedNode) || previewNodeBlockCount(resolvedNode),
    placement,
    targetNode: resolvedNode,
  };
}
