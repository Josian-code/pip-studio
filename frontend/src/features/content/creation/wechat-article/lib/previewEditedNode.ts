import { normalizePreviewQuoteLineStyles } from "./previewQuoteDom";
import { normalizePreviewTableHeaderTextStyles } from "./previewTableDom";
import { stripPreviewEditingAttrs } from "@/features/content/rich-editor";

function isDomElement(node: unknown): node is Element {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

export function syncElementAttrs(target: Element | null | undefined, source: Element | null | undefined) {
  if (!target || !source) return;
  Array.from(target.attributes || []).forEach((attr) => target.removeAttribute(attr.name));
  Array.from(source.attributes || []).forEach((attr) => target.setAttribute(attr.name, attr.value));
}

export function serializePreviewEditedNode(node: unknown) {
  if (!isDomElement(node)) return "";
  normalizePreviewTableHeaderTextStyles(node);
  normalizePreviewQuoteLineStyles(node);
  const clone = node.cloneNode(true);
  if (!isDomElement(clone)) return "";
  normalizePreviewTableHeaderTextStyles(clone);
  normalizePreviewQuoteLineStyles(clone);
  stripPreviewEditingAttrs(clone);
  // 点击预览或右键选区会留下空 style，不能将纯选区操作记成正文修改。
  if (!clone.getAttribute("style")?.trim()) clone.removeAttribute("style");
  return clone.outerHTML.trim();
}

export function parsePreviewEditedElement(html: unknown, doc: Document = document) {
  const wrapper = doc.createElement("template");
  wrapper.innerHTML = String(html || "").trim();
  const element = Array.from(wrapper.content?.childNodes || []).find((node) => isDomElement(node));
  return isDomElement(element) ? element : null;
}

export function previewInlineTagNameFromHtml(html: unknown, doc: Document = document) {
  const element = parsePreviewEditedElement(html, doc);
  return String(element?.tagName || "").toLowerCase();
}
