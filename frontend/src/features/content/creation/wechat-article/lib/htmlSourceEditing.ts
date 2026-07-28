import { collectHtmlSourceLogicalBlocks, htmlSourceModuleEntries } from "./htmlSourceBlocks";
import { imageSourceDescriptor, removeMatchingImagePlaceholdersFromBlocks } from "./previewImageBlocks";
import type { ImageDescriptor } from "./previewImageBlocks";

type DeleteHtmlSourceBlocksResult = {
  html: string;
  removed: boolean;
  removedPlaceholderCount: number;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

export function isTemplateAssetSourceElement(node: unknown): boolean {
  if (!isDomElement(node)) return false;
  return node.getAttribute("data-ww-source") === "template-asset" || node.hasAttribute("data-template-asset-id");
}

function sourceTemplateAssetRoot(node: unknown, boundary: Element | null = null): Element | null {
  if (!isDomElement(node)) return null;
  const root = isTemplateAssetSourceElement(node)
    ? node
    : node.closest?.("[data-ww-source='template-asset'], [data-template-asset-id]");
  if (!isDomElement(root)) return null;
  if (boundary && root !== boundary && !boundary.contains(root)) return null;
  return root;
}

function addSourceDeletionTarget(targets: Set<Element>, node: unknown): void {
  if (!isDomElement(node)) return;
  for (const existing of Array.from(targets)) {
    if (existing === node || existing.contains?.(node)) return;
    if (node.contains?.(existing)) {
      targets.delete(existing);
    }
  }
  targets.add(node);
}

export function htmlSourceDeletionTargets(wrapper: unknown, targetIndex: unknown, blockCount: unknown = 1): Element[] {
  const numericIndex = Number(targetIndex);
  if (!Number.isFinite(numericIndex)) return [];
  const safeCount = Math.max(1, Math.floor(Number(blockCount) || 1));
  const endIndex = numericIndex + safeCount;
  const blocks = collectHtmlSourceLogicalBlocks(wrapper);
  const targets = new Set<Element>();
  const targetBlock = blocks[numericIndex] || null;
  const boundary = isDomElement(wrapper) ? wrapper : null;
  const assetRoot = sourceTemplateAssetRoot(targetBlock, boundary);
  if (assetRoot) {
    addSourceDeletionTarget(targets, assetRoot);
  }

  htmlSourceModuleEntries(wrapper).forEach((entry) => {
    if (!entry?.node || entry.end <= numericIndex || entry.start >= endIndex) return;
    if (isTemplateAssetSourceElement(entry.node)) {
      addSourceDeletionTarget(targets, entry.node);
      return;
    }
    for (let index = Math.max(numericIndex, entry.start); index < Math.min(endIndex, entry.end); index += 1) {
      addSourceDeletionTarget(targets, blocks[index]);
    }
  });

  if (!targets.size && isDomElement(targetBlock)) {
    addSourceDeletionTarget(targets, targetBlock);
  }
  return Array.from(targets);
}

export function removeMatchingImagePlaceholders(
  wrapper: unknown,
  descriptor: ImageDescriptor | null | undefined,
  excludedNode: Element | null = null
): number {
  if (!wrapper) return 0;
  return removeMatchingImagePlaceholdersFromBlocks(collectHtmlSourceLogicalBlocks(wrapper), descriptor, excludedNode);
}

export function deleteHtmlSourceBlocksAtIndex(
  sourceHtml: unknown,
  targetIndex: unknown,
  blockCount: unknown = 1
): DeleteHtmlSourceBlocksResult {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const numericIndex = Number(targetIndex);
  if (!Number.isFinite(numericIndex)) {
    return { html: String(sourceHtml || ""), removed: false, removedPlaceholderCount: 0 };
  }
  const targets = htmlSourceDeletionTargets(wrapper, numericIndex, blockCount);
  if (!targets.length) {
    return { html: String(sourceHtml || ""), removed: false, removedPlaceholderCount: 0 };
  }
  let removedPlaceholderCount = 0;
  targets.forEach((target) => {
    if (target.querySelector?.("img")) {
      removedPlaceholderCount += removeMatchingImagePlaceholders(wrapper, imageSourceDescriptor(target), target);
    }
  });
  targets.forEach((target) => target.remove());
  return {
    html: wrapper.innerHTML.trim(),
    removed: true,
    removedPlaceholderCount,
  };
}

export function deleteHtmlSourceBlockAtIndex(sourceHtml: unknown, targetIndex: unknown): DeleteHtmlSourceBlocksResult {
  return deleteHtmlSourceBlocksAtIndex(sourceHtml, targetIndex, 1);
}

export function replaceHtmlSourceBlocksAtIndex(
  sourceHtml: unknown,
  targetIndex: unknown,
  blockCount: unknown,
  replacementHtml: unknown
): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const numericIndex = Number(targetIndex);
  if (!Number.isFinite(numericIndex)) return String(sourceHtml || "");
  const targets = htmlSourceDeletionTargets(wrapper, numericIndex, blockCount);
  if (!targets.length) return String(sourceHtml || "");
  const fragment = document.createElement("div");
  fragment.innerHTML = String(replacementHtml || "").trim();
  const nodes = Array.from(fragment.childNodes);
  const [firstTarget, ...remainingTargets] = targets;
  if (!isDomElement(firstTarget)) return String(sourceHtml || "");
  if (!nodes.length) {
    firstTarget.remove();
  } else {
    firstTarget.replaceWith(...nodes);
  }
  remainingTargets.forEach((target) => target.remove());
  return wrapper.innerHTML.trim();
}
