export function isDomElement(node: unknown): node is Element {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

export function escapeHtml(text: unknown): string {
  return String(text || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}
