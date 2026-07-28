export interface HtmlAttrs {
  [key: string]: unknown;
}

export type ParsedRawHtmlTag = {
  tagName: string;
  htmlAttrs: HtmlAttrs;
};

export function escapeHtml(text: unknown): string {
  return String(text || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function escapeHtmlAttribute(value: unknown): string {
  return escapeHtml(value).replace(/"/g, "&quot;");
}

export function createStyleMap(styleText: unknown): Map<string, string> {
  const entries = String(styleText || "")
    .split(";")
    .map((item) => item.trim())
    .filter(Boolean);
  const map = new Map<string, string>();
  for (const entry of entries) {
    const index = entry.indexOf(":");
    if (index < 0) continue;
    const key = entry.slice(0, index).trim().toLowerCase();
    const value = entry.slice(index + 1).trim();
    if (key) {
      map.set(key, value);
    }
  }
  return map;
}

export function serializeStyleMap(styleMap: Map<string, string>): string {
  return Array.from(styleMap.entries())
    .map(([key, value]) => `${key}: ${value}`)
    .join("; ");
}

export function getStyleValue(styleText: unknown, propertyName: unknown): string {
  return (
    createStyleMap(styleText).get(
      String(propertyName || "")
        .trim()
        .toLowerCase()
    ) || ""
  );
}

export function parseRawHtmlTag(rawHTML: unknown, fallbackTag = "blockquote"): ParsedRawHtmlTag {
  const wrapper = document.createElement("div");
  const tagName =
    String(rawHTML || "")
      .trim()
      .split(/\s+/, 1)[0] || fallbackTag;
  try {
    wrapper.innerHTML = `<${rawHTML || fallbackTag}></${tagName}>`;
  } catch {
    wrapper.innerHTML = `<${fallbackTag}></${fallbackTag}>`;
  }
  const element = wrapper.firstElementChild;
  if (!(element instanceof HTMLElement)) {
    return { tagName: fallbackTag, htmlAttrs: {} };
  }
  const htmlAttrs: HtmlAttrs = {};
  Array.from(element.attributes).forEach((attr) => {
    htmlAttrs[attr.name] = attr.value;
  });
  return { tagName: element.tagName.toLowerCase(), htmlAttrs };
}

export function serializeRawHtmlTag(tagName: string, htmlAttrs?: HtmlAttrs): string {
  const attrs = Object.entries(htmlAttrs || {})
    .filter(([, value]) => value !== null && value !== undefined && String(value).trim())
    .map(([key, value]) => `${key}="${escapeHtmlAttribute(String(value))}"`);
  return attrs.length ? `${tagName} ${attrs.join(" ")}` : tagName;
}

export function cleanHtmlAttrs(htmlAttrs: HtmlAttrs = {}): HtmlAttrs {
  return Object.fromEntries(
    Object.entries(htmlAttrs).filter(([, value]) => value !== null && value !== undefined && String(value).trim())
  );
}
