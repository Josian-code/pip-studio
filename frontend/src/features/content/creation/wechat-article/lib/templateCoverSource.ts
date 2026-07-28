import { collectHtmlSourceLogicalBlocks } from "./htmlSourceBlocks";

function isDomElement(node: unknown): node is Element {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

export function isGeneratedTemplateCoverPreviewNode(node: unknown): boolean {
  if (!isDomElement(node)) return false;
  const assetId = String(node.getAttribute("data-template-asset-id") || "").trim();
  return node.getAttribute("data-preview-target") === "title" || /:cover$/.test(assetId);
}

export function htmlSourceWithTemplateCoverHidden(sourceHtml: unknown, titleIndex: unknown = null): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const existing = wrapper.querySelector("[data-template-cover-hidden]");
  if (!existing) {
    const marker = document.createElement("p");
    marker.setAttribute("data-template-cover-hidden", "1");
    marker.setAttribute("style", "display:none;");
    wrapper.prepend(marker);
  }
  const numericIndex = Number(titleIndex);
  if (Number.isFinite(numericIndex)) {
    const blocks = collectHtmlSourceLogicalBlocks(wrapper).filter(
      (block: Element) => !block.hasAttribute?.("data-template-cover-hidden")
    );
    const target = blocks[numericIndex] || null;
    if (isDomElement(target) && String(target.tagName || "").toLowerCase() === "h1") {
      target.remove();
    }
  }
  return wrapper.innerHTML.trim();
}

export function htmlSourceWithTemplateCoverSubtitle(sourceHtml: unknown, subtitle = ""): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  let marker = wrapper.querySelector("[data-template-cover-meta]");
  if (!marker) {
    marker = document.createElement("p");
    marker.setAttribute("data-template-cover-meta", "1");
    marker.setAttribute("style", "display:none;");
    wrapper.prepend(marker);
  }
  marker.setAttribute("data-template-cover-subtitle", String(subtitle || "").trim());
  return wrapper.innerHTML.trim();
}
