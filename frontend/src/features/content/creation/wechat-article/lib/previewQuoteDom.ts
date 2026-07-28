function isDomElement(node: unknown): node is HTMLElement {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

export function previewQuoteAccentVisible(node: unknown, fallback = false): boolean {
  if (!isDomElement(node)) return Boolean(fallback);
  const attrValue = String(node.getAttribute("data-quote-line") || "").trim();
  if (attrValue) return attrValue !== "0";
  const borderStyle = String(node.style.borderLeftStyle || "")
    .trim()
    .toLowerCase();
  const borderWidth = String(node.style.borderLeftWidth || "")
    .trim()
    .toLowerCase();
  return Boolean(borderStyle && borderStyle !== "none" && borderWidth && borderWidth !== "0px" && borderWidth !== "0");
}

export function suppressPreviewQuoteAccent(node: unknown): void {
  if (!isDomElement(node) || String(node.tagName || "").toLowerCase() !== "blockquote") return;
  node.style.borderLeft = "0";
  node.style.borderLeftStyle = "none";
  node.style.borderLeftWidth = "0";
  node.style.borderLeftColor = "transparent";
  node.setAttribute("data-quote-line", "0");
}

export function normalizePreviewQuoteLineStyles(root: unknown): void {
  if (!isDomElement(root)) return;
  const nodes = [
    ...(String(root.tagName || "").toLowerCase() === "blockquote" ? [root] : []),
    ...Array.from(root.querySelectorAll?.("blockquote") || []),
  ];
  nodes.forEach((node) => {
    const attrValue = String(node.getAttribute("data-quote-line") || "").trim();
    if (attrValue === "1") return;
    if (!attrValue && previewQuoteAccentVisible(node)) return;
    suppressPreviewQuoteAccent(node);
  });
}
