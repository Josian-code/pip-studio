import { isDomElement } from "./dom";

export type AttributeNode = {
  getAttribute?: ((name: string) => string | null | undefined) | undefined;
};

type PreviewNodeKeyOptions = {
  isGeneratedCover?: ((node: Element) => boolean) | undefined;
  closestTemplateAssetNode?: ((node: Element) => unknown) | undefined;
};

function nodeAttribute(node: AttributeNode | null | undefined, name: string): string | null | undefined {
  return node?.getAttribute?.(name);
}

export function previewNodeIndex(node?: AttributeNode | null): number | null {
  const sourceIndex = Number(nodeAttribute(node, "data-preview-source-index"));
  if (Number.isFinite(sourceIndex)) return sourceIndex;
  const blockIndex = Number(nodeAttribute(node, "data-preview-block-index"));
  return Number.isFinite(blockIndex) ? blockIndex : null;
}

export function previewNodeBlockCount(node?: AttributeNode | null): number {
  const sourceCount = Number(nodeAttribute(node, "data-preview-source-count"));
  if (Number.isFinite(sourceCount) && sourceCount > 0) return sourceCount;
  const blockCount = Number(nodeAttribute(node, "data-preview-block-count"));
  return Number.isFinite(blockCount) && blockCount > 0 ? blockCount : 1;
}

export function previewNodeKey(node: unknown, options: PreviewNodeKeyOptions = {}): string {
  if (!isDomElement(node)) return "";
  const element = node as Element;
  if (options.isGeneratedCover?.(element)) {
    return `cover:${element.getAttribute("data-template-asset-id") || "title"}`;
  }
  const root = options.closestTemplateAssetNode?.(element);
  if (isDomElement(root) && root !== element) {
    return previewNodeKey(root, options);
  }
  const assetId = element.getAttribute("data-template-asset-id");
  if (assetId) {
    const position = element.getAttribute("data-preview-source-index") ?? element.getAttribute("data-preview-block-index");
    return position === null ? `asset:${assetId}` : `asset:${assetId}:${position}`;
  }
  const target = element.getAttribute("data-preview-target");
  if (target) return `target:${target}`;
  const sourceIndex = element.getAttribute("data-preview-source-index");
  if (sourceIndex !== null) return `source:${sourceIndex}`;
  const blockIndex = element.getAttribute("data-preview-block-index");
  if (blockIndex !== null) return `block:${blockIndex}`;
  return "";
}
