function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as Node).nodeType === 1);
}

function escapeHtml(text: unknown): string {
  return String(text || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function normalizePreviewPlainTextHtml(text: unknown): string {
  const lines = String(text || "")
    .replace(/\u00a0/g, " ")
    .split(/\n+/)
    .map((line) => line.trim())
    .filter(Boolean);
  if (!lines.length) {
    return "<br>";
  }
  return lines.map((line) => escapeHtml(line)).join("<br>");
}

export function unwrapPreviewAnchor(anchor: unknown): boolean {
  if (!isDomElement(anchor) || !anchor.parentNode) return false;
  const parent = anchor.parentNode;
  while (anchor.firstChild) {
    parent.insertBefore(anchor.firstChild, anchor);
  }
  parent.removeChild(anchor);
  return true;
}

export function previewFragmentHtml(fragment: Node): string {
  const wrapper = document.createElement("div");
  wrapper.appendChild(fragment.cloneNode(true));
  return wrapper.innerHTML.trim();
}

export function previewFragmentText(fragment: Node): string {
  const wrapper = document.createElement("div");
  wrapper.appendChild(fragment.cloneNode(true));
  return String(wrapper.textContent || "")
    .replace(/\s+/g, " ")
    .trim();
}

export function previewTextCompareKey(value: unknown = ""): string {
  return String(value || "").replace(/\s+/g, "");
}

export function previewRangeCoversWholeNode(range: Range | null | undefined, node: unknown): boolean {
  if (!range || !isDomElement(node)) return false;
  return previewTextCompareKey(range.toString()) === previewTextCompareKey(node.textContent || "");
}
