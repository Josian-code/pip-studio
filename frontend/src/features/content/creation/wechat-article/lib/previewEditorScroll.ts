import { scrollMetricsForElement } from "./previewScrollMetrics";

export const STREAM_EDITOR_LOGICAL_BLOCK_SELECTOR =
  "[data-ww-source='template-asset'],[data-template-asset-id],p,blockquote,h1,h2,h3,h4,h5,h6,h7,pre,hr,ul,ol,table";

type LogicalBlockOptions = {
  isTemplateAssetSourceElement?: ((node: unknown) => boolean) | undefined;
  headingTags?: string[] | undefined;
  inlineBlockTags?: string[] | undefined;
  logicalBlockSelector?: string | undefined;
  blockIndex?: unknown | undefined;
  blockProgress?: unknown | undefined;
};

type ScrollHost = Element & {
  clientHeight: number;
  scrollHeight: number;
  scrollTop?: unknown | undefined;
};

export function isStreamEditorLogicalBlock(node: unknown, options: LogicalBlockOptions = {}): boolean {
  if (options.isTemplateAssetSourceElement?.(node)) return true;
  const tagName = (node as { tagName?: string } | null | undefined)?.tagName?.toLowerCase?.() || "";
  if (!tagName) return false;
  if (tagName === "hr") return true;
  if (tagName === "ul" || tagName === "ol") {
    return Boolean((node as Element).querySelector(":scope > li"));
  }
  if (tagName === "table") {
    return Boolean((node as Element).querySelector("tr"));
  }
  const headingTags = options.headingTags || ["h1", "h2", "h3", "h4", "h5", "h6"];
  const inlineBlockTags = options.inlineBlockTags || [];
  return ["p", "blockquote", ...headingTags, "pre", ...inlineBlockTags].includes(tagName);
}

export function streamEditorLogicalBlocks(
  host: Element | null | undefined,
  options: LogicalBlockOptions = {}
): Element[] {
  const root =
    host?.querySelector?.(".article-preview-editor-prose") ||
    (host?.matches?.(".article-preview-editor-prose") ? host : null);
  if (!root) return [];
  const selector = options.logicalBlockSelector || STREAM_EDITOR_LOGICAL_BLOCK_SELECTOR;
  return Array.from(root.querySelectorAll(selector)).filter((node) => {
    if (!isStreamEditorLogicalBlock(node, options)) return false;
    const parentLogical = node.parentElement?.closest?.(selector);
    return !parentLogical || !root.contains(parentLogical);
  });
}

export function streamEditorViewportBlockMetrics(host: Element | null | undefined, options: LogicalBlockOptions = {}) {
  if (!host) return { index: 0, progress: 0 };
  const blocks = streamEditorLogicalBlocks(host, options);
  if (!blocks.length) return { index: 0, progress: 0 };
  const hostRect = host.getBoundingClientRect();
  const targetY = hostRect.top + 24;
  const blockIndex = blocks.findIndex((block) => block.getBoundingClientRect().bottom >= targetY);
  const safeIndex = blockIndex >= 0 ? blockIndex : blocks.length - 1;
  const currentBlock = blocks[safeIndex];
  if (!currentBlock) return { index: 0, progress: 0 };
  const currentRect = currentBlock.getBoundingClientRect();
  const nextRect = blocks[safeIndex + 1]?.getBoundingClientRect?.();
  const distance = nextRect ? Math.max(1, nextRect.top - currentRect.top) : Math.max(1, currentRect.height);
  return {
    index: safeIndex,
    progress: Math.min(1, Math.max(0, (targetY - currentRect.top) / distance)),
  };
}

export function streamEditorScrollMetrics(
  host: ScrollHost | null | undefined,
  metrics: LogicalBlockOptions | null = null,
  options: LogicalBlockOptions = {}
) {
  const fallback = metrics && typeof metrics === "object" ? metrics : {};
  if (!host) {
    return Object.keys(fallback).length ? fallback : null;
  }
  const baseMetrics = scrollMetricsForElement(host);
  const blockMetrics =
    Number.isFinite(Number(fallback.blockIndex)) && Number.isFinite(Number(fallback.blockProgress))
      ? {
          index: Number(fallback.blockIndex),
          progress: Number(fallback.blockProgress),
        }
      : streamEditorViewportBlockMetrics(host, options);
  return {
    ...baseMetrics,
    blockIndex: Number.isFinite(Number(blockMetrics.index)) ? Number(blockMetrics.index) : 0,
    blockProgress: Number.isFinite(Number(blockMetrics.progress)) ? Number(blockMetrics.progress) : 0,
  };
}
