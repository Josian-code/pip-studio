import { normalizeTemplateComponentHtml } from "@/features/material/assets";

import {
  buildPreservedTextSlotOverrides,
  findStreamingTemplateComponent,
  streamingComponentTypesForNode,
  streamingNodePlainText,
  templateAssetComponentOrigin,
  templateComponentHtml,
  templateComponentSlotKeys,
} from "./templateComponentMatching";
import { tagTemplateAssetSourceHtml } from "./templateAssetSourceHtml";
import {
  normalizeTemplateComponentForRuntime,
  templateComponentId,
  templateComponentType,
} from "./templateComponentRuntime";
import type { TemplateComponentLike, TemplateSlotOverrides } from "../types/templateComponentTypes";

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

function escapeHtml(text: unknown): string {
  return String(text || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function streamingSlotOverridesForNode(component: TemplateComponentLike, node: unknown): TemplateSlotOverrides {
  const slotKeys = templateComponentSlotKeys(component);
  const overrides: TemplateSlotOverrides = Object.fromEntries(slotKeys.map((key) => [key, ""]));
  const componentType = templateComponentType(component).toLowerCase();
  const text = streamingNodePlainText(node as Node | null | undefined);
  Object.assign(overrides, buildPreservedTextSlotOverrides(component, text));
  if (!isDomElement(node)) return overrides;

  if (
    componentType === "list_card" ||
    componentType === "trend_list" ||
    componentType === "hot_list" ||
    componentType === "process"
  ) {
    const items = Array.from(node.querySelectorAll("li"))
      .map((item) =>
        String(item.textContent || "")
          .replace(/\s+/g, " ")
          .trim()
      )
      .filter(Boolean);
    ["item_a", "item_b", "item_c", "item_d", "item_e"].forEach((key, index) => {
      if (slotKeys.includes(key)) overrides[key] = items[index] || "";
    });
  }

  if (componentType === "data_card") {
    const cells = Array.from(node.querySelectorAll("th,td"))
      .map((cell) =>
        String(cell.textContent || "")
          .replace(/\s+/g, " ")
          .trim()
      )
      .filter(Boolean);
    if (slotKeys.includes("label")) overrides["label"] = cells[0] || "";
    if (slotKeys.includes("value")) overrides["value"] = cells[1] || cells[0] || "";
    if (slotKeys.includes("text")) overrides["text"] = cells.slice(2).join("；") || text;
    if (slotKeys.includes("summary")) overrides["summary"] = cells.slice(2).join("；") || text;
  }

  return overrides;
}

export function hydrateStreamingTemplateComponentHtml(
  component: TemplateComponentLike,
  slotOverrides: TemplateSlotOverrides = {}
): string {
  const normalizedComponent = normalizeTemplateComponentForRuntime(component);
  const html = templateComponentHtml(normalizedComponent);
  if (!html) return "";
  const hydrated = html.replace(/\{\{\s*([^{}]+?)\s*\}\}/g, (_match, slotName) => {
    const key = String(slotName || "").trim();
    return escapeHtml(Object.prototype.hasOwnProperty.call(slotOverrides, key) ? slotOverrides[key] : "");
  });
  return normalizeTemplateComponentHtml(normalizedComponent, hydrated);
}

export function renderStreamingTemplateNode(node: unknown, components: unknown = []): string {
  if (!node) return "";
  if ((node as { nodeType?: unknown }).nodeType === 3) {
    return escapeHtml((node as { textContent?: unknown }).textContent || "");
  }
  if (!isDomElement(node)) return "";
  const tagName = String(node.tagName || "").toLowerCase();
  if (tagName === "table") {
    return node.outerHTML || "";
  }
  if (node.hasAttribute("data-ai-inline-image-slot") || node.hasAttribute("data-generated-inline-image")) {
    return node.outerHTML || "";
  }
  if (node.hasAttribute("data-template-asset-id") || node.getAttribute("data-ww-source") === "template-asset") {
    return node.outerHTML || "";
  }
  const component = findStreamingTemplateComponent(components, streamingComponentTypesForNode(node), tagName);
  if (!component) return node.outerHTML || "";
  const html = hydrateStreamingTemplateComponentHtml(component, streamingSlotOverridesForNode(component, node));
  return html
    ? tagTemplateAssetSourceHtml(html, templateComponentId(component), templateAssetComponentOrigin(component))
    : node.outerHTML || "";
}

export function renderStreamingFragmentWithTemplateComponents(fragment: unknown, components: unknown = []): string {
  const Parser = globalThis.DOMParser;
  if (!Parser) return String(fragment || "").trim();
  const doc = new Parser().parseFromString(`<div data-stream-root="1">${String(fragment || "")}</div>`, "text/html");
  const root = doc.querySelector("[data-stream-root='1']");
  if (!root) return String(fragment || "").trim();
  return Array.from(root.childNodes || [])
    .map((node) => renderStreamingTemplateNode(node, components))
    .join("")
    .trim();
}

export function appendMissingStreamingCloseTags(fragment: unknown, tagName: unknown): string {
  const raw = String(fragment || "");
  const tag = String(tagName || "").toLowerCase();
  if (!tag) return raw;
  const openCount = (raw.match(new RegExp(`<${tag}(?:\\s|>|/)`, "gi")) || []).length;
  const closeCount = (raw.match(new RegExp(`</${tag}\\s*>`, "gi")) || []).length;
  const missing = Math.max(0, openCount - closeCount);
  return missing ? `${raw}${`</${tag}>`.repeat(missing)}` : raw;
}

export function completeOpenStreamingTables(fragment: unknown): string {
  const raw = String(fragment || "");
  const lower = raw.toLowerCase();
  const lastOpen = lower.lastIndexOf("<table");
  if (lastOpen < 0 || lastOpen <= lower.lastIndexOf("</table>")) return raw;
  return ["th", "td", "tr", "thead", "tbody", "table"].reduce(
    (html, tagName) => appendMissingStreamingCloseTags(html, tagName),
    raw
  );
}
