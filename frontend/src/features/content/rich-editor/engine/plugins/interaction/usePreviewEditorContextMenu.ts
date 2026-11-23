import { mountPreviewContextMenu } from "./previewContextMenu";

type PreviewContextMenuDeletePayload = {
  blockCount: unknown;
  event: MouseEvent | PointerEvent;
  node: Element;
  sourceIndex: number;
};

type PreviewEditorContextMenuOptions = {
  canOpenWithoutIndex?: ((node: Element) => boolean) | undefined;
  deleteLabel?: string | undefined;
  deleteNode?: ((payload: PreviewContextMenuDeletePayload) => unknown) | undefined;
  getNodeBlockCount?: ((node: Element) => unknown) | undefined;
  getNodeIndex?: ((node: Element) => unknown) | undefined;
  onClose?: (() => void) | undefined;
};

type PreviewContextMenuOpenOptions = {
  actions?: ReadonlyArray<{ label: string; run: () => void }>;
  deleteLabel?: string | undefined;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

export function usePreviewEditorContextMenu(options: PreviewEditorContextMenuOptions = {}) {
  const getNodeIndex = options.getNodeIndex || (() => null);
  const getNodeBlockCount = options.getNodeBlockCount || (() => 1);
  const canOpenWithoutIndex = options.canOpenWithoutIndex || (() => false);
  const deleteNode = options.deleteNode || (() => false);

  let cleanup: (() => void) | null = null;

  function clear() {
    if (!cleanup) return false;
    cleanup();
    cleanup = null;
    return true;
  }

  function open(
    doc: Document | null | undefined,
    blockNode: unknown,
    event: MouseEvent | PointerEvent,
    openOptions: PreviewContextMenuOpenOptions = {}
  ) {
    if (!doc?.body || !isDomElement(blockNode)) return false;
    clear();
    const sourceIndex = Number(getNodeIndex(blockNode));
    const allowedWithoutIndex = canOpenWithoutIndex(blockNode);
    if (!Number.isFinite(sourceIndex) && !allowedWithoutIndex) return false;
    const blockCount = getNodeBlockCount(blockNode);
    cleanup = mountPreviewContextMenu(doc, event, {
      actions: openOptions.actions,
      deleteLabel: openOptions.deleteLabel || options.deleteLabel,
      onClose: () => {
        cleanup = null;
        options.onClose?.();
      },
      onDelete: () =>
        deleteNode({
          blockCount,
          event,
          node: blockNode,
          sourceIndex,
        }),
    });
    return Boolean(cleanup);
  }

  function hasMenu() {
    return Boolean(cleanup);
  }

  return {
    clear,
    hasMenu,
    open,
  };
}
