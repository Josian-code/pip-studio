import { normalizeHtmlSourceForEditor as normalizeWechatHtmlSourceForEditor } from "../../lib/htmlSourceNormalization";
import { syncPreviewMovableImageBlocks } from "../../lib/previewImageBlocks";
import { injectPreviewInteractionStyle } from "../../lib/previewInteractionStyle";
import { previewDropTargetInfo as resolvePreviewDropTargetInfo } from "../../lib/previewDragDrop";
import type { PreviewDropTargetOptions } from "../../lib/previewDragDrop";

type RefLike<T = unknown> = {
  value: T;
};
type PreviewIndexedNodes = PreviewDropTargetOptions["indexedNodes"];

type PreviewFrameBridgeOptions = {
  closestTemplateAssetPreviewNode: (node: Element | null) => Element | null;
  findPreviewNodeForBlock: (index: unknown) => Element | null;
  getActiveBlockIndex: () => unknown;
  getPreviewNodeBlockCount: (node: Element) => number;
  getPreviewNodeIndex: (node: Element) => unknown;
  isPreviewInlineEditEnabled: () => boolean;
  normalizePreviewHeadingTypography: (root: unknown) => unknown;
  previewFrame: RefLike<HTMLIFrameElement | null | undefined>;
  previewIndexedNodes: () => PreviewIndexedNodes;
  previewInteractiveSelector: string;
};

export function useNewArticlePreviewFrameBridge(options: PreviewFrameBridgeOptions) {
  function getPreviewDocument() {
    return options.previewFrame.value?.contentDocument || options.previewFrame.value?.contentWindow?.document || null;
  }

  function setPreviewFrame(element: HTMLIFrameElement | null) {
    options.previewFrame.value = element;
  }

  function normalizeHtmlSourceForEditor(html: unknown, fallbackTitle = "") {
    return normalizeWechatHtmlSourceForEditor(html, {
      fallbackTitle,
      normalizeHeadingTypography: (root: unknown) => options.normalizePreviewHeadingTypography(root),
    });
  }

  function ensurePreviewInteractionStyle(doc: Document | null | undefined) {
    injectPreviewInteractionStyle(doc);
  }

  function ensurePreviewMovableImageBlocks(doc: Document | null | undefined) {
    syncPreviewMovableImageBlocks(doc, {
      enabled: options.isPreviewInlineEditEnabled(),
      getNodeIndex: options.getPreviewNodeIndex,
    });
  }

  function previewDropTargetInfo(event: DragEvent) {
    return resolvePreviewDropTargetInfo(event, {
      doc: getPreviewDocument(),
      indexedNodes: options.previewIndexedNodes(),
      activeIndex: options.getActiveBlockIndex(),
      interactiveSelector: options.previewInteractiveSelector,
      closestAtomicNode: options.closestTemplateAssetPreviewNode,
      findNodeForBlock: options.findPreviewNodeForBlock,
      getNodeBlockCount: options.getPreviewNodeBlockCount,
    });
  }

  return {
    ensurePreviewInteractionStyle,
    ensurePreviewMovableImageBlocks,
    getPreviewDocument,
    normalizeHtmlSourceForEditor,
    previewDropTargetInfo,
    setPreviewFrame,
  };
}
