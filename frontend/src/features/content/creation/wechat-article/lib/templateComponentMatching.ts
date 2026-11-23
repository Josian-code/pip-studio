import { normalizeTemplateComponentHtml } from "@/features/material/assets";
import type { TemplateComponentLike, TemplateSlotOverrides } from "../types/templateComponentTypes";
import {
  normalizeTemplateComponentForRuntime,
  templateComponentId,
  templateComponentMockData,
  templateComponentNormalizedHtml,
  templateComponentOriginValue,
  templateComponentRawHtml,
  templateComponentType,
  templateComponentWechatSafeHtml,
} from "./templateComponentRuntime";

type TemplateComponentSlotLike = {
  kind?: unknown | undefined;
  original?: unknown | undefined;
  type?: unknown | undefined;
};

export type UsableTemplateComponentOptions = {
  includeSynthetic?: boolean | undefined;
};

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

export function isSyntheticTemplateComponent(component: TemplateComponentLike | null | undefined): boolean {
  return templateComponentId(component).startsWith("synthetic:");
}

export function templateComponentHtml(component: TemplateComponentLike | null | undefined): string {
  return (
    templateComponentWechatSafeHtml(component) ||
    templateComponentNormalizedHtml(component) ||
    templateComponentRawHtml(component)
  ).trim();
}

function templateHeadingTagForComponent(component: TemplateComponentLike | null | undefined): string {
  const html = templateComponentHtml(component).toLowerCase();
  const match = html.match(/<h([1-6])\b/);
  return match ? `h${match[1]}` : "";
}

function templateHeadingLabelForComponent(component: TemplateComponentLike | null | undefined): string {
  const tagName = templateHeadingTagForComponent(component);
  if (tagName === "h4" || tagName === "h5" || tagName === "h6") return "小标题";
  if (tagName === "h3") return "中标题";
  if (tagName === "h1" || tagName === "h2") return "大标题";
  const componentType = templateComponentType(component).toLowerCase();
  if (componentType === "section_header") return "大标题";
  if (componentType === "subsection_header") return "中标题";
  return "标题";
}

function componentSlotFallbackValue(
  component: TemplateComponentLike | null | undefined,
  slotName: string,
  slotOverrides: TemplateSlotOverrides = {}
): unknown {
  if (
    slotOverrides &&
    Object.prototype.hasOwnProperty.call(slotOverrides, slotName) &&
    slotOverrides[slotName] !== undefined &&
    slotOverrides[slotName] !== null &&
    String(slotOverrides[slotName]).trim()
  ) {
    return slotOverrides[slotName];
  }
  const mockData = templateComponentMockData(component);
  if (mockData[slotName] !== undefined && mockData[slotName] !== null && String(mockData[slotName]).trim()) {
    return mockData[slotName];
  }
  const slot = component?.slots?.[slotName] || {};
  if (typeof slot === "string" && slot.trim()) {
    return slot;
  }
  const slotRecord: TemplateComponentSlotLike = slot && typeof slot === "object" ? slot : {};
  if (slotRecord.original !== undefined && slotRecord.original !== null && String(slotRecord.original).trim()) {
    return slotRecord.original;
  }
  const kind = String(slotRecord.kind || slotRecord.type || slotName || "")
    .trim()
    .toLowerCase();
  if (kind === "image_url") return "https://picsum.photos/800/420";
  if (kind === "image_alt") return "示例图片";
  if (kind === "section_title" || kind === "item_title" || kind === "title") {
    return templateHeadingLabelForComponent(component);
  }
  if (kind === "quote") return "这里是一句需要重点强调的判断。";
  if (kind === "key_point") return "这里是一条核心观点。";
  if (kind === "data_value") return "42%";
  if (kind === "list_item") return "列表要点";
  if (kind === "label") {
    const componentType = templateComponentType(component);
    if (componentType === "subsection_header") return "1";
    if (componentType === "quote") return "";
    if (componentType === "data_card") return "指标";
    return "标签";
  }
  return "这里是一段可直接编辑的正文。";
}

export function hydrateTemplateComponentHtml(
  component: TemplateComponentLike | null | undefined,
  slotOverrides: TemplateSlotOverrides = {}
): string {
  const normalizedComponent = normalizeTemplateComponentForRuntime(component);
  const html = templateComponentHtml(normalizedComponent);
  if (!html) return "";
  const hydrated = html.replace(/\{\{\s*([^{}]+?)\s*\}\}/g, (_match, slotName) =>
    escapeHtml(componentSlotFallbackValue(normalizedComponent, String(slotName || "").trim(), slotOverrides))
  );
  return normalizeTemplateComponentHtml(normalizedComponent, hydrated);
}

export function templateComponentSlotKeys(component: TemplateComponentLike | null | undefined): string[] {
  const keys = new Set(Object.keys(component?.slots || {}));
  const html = templateComponentHtml(component);
  html.replace(/\{\{\s*([^{}]+?)\s*\}\}/g, (_match, slotName) => {
    const key = String(slotName || "").trim();
    if (key) keys.add(key);
    return _match;
  });
  return Array.from(keys);
}

export function buildPreservedTextSlotOverrides(
  component: TemplateComponentLike | null | undefined,
  preservedText: unknown
): TemplateSlotOverrides {
  const text = String(preservedText || "").trim();
  if (!text) return {};
  const componentType = templateComponentType(component).toLowerCase();
  const slotKeys = templateComponentSlotKeys(component);
  const slotSet = new Set(slotKeys);
  const overrides: TemplateSlotOverrides = {};
  const setFirstAvailable = (candidates: string[], value: unknown = text): boolean => {
    const key = candidates.find((item) => slotSet.has(item));
    if (key) {
      overrides[key] = value;
      return true;
    }
    return false;
  };

  if (componentType === "section_header" || componentType === "subsection_header") {
    setFirstAvailable(["title", "section_title", "heading", "headline"], text);
    return overrides;
  }

  if (componentType === "quote") {
    setFirstAvailable(["quote", "text", "body", "content"], text);
    return overrides;
  }

  if (componentType === "key_point" || componentType === "warning") {
    setFirstAvailable(["text", "body", "content", "quote", "key_point"], text);
    return overrides;
  }

  if (componentType === "image_card") {
    setFirstAvailable(["caption", "image_alt", "alt", "text", "body", "content"], text);
    return overrides;
  }

  if (componentType === "conclusion" || componentType === "footer") {
    setFirstAvailable(["cta", "text", "body", "content", "summary"], text);
    return overrides;
  }

  if (componentType === "data_card") {
    setFirstAvailable(["text", "body", "content", "summary"], text);
    return overrides;
  }

  if (
    componentType === "list_card" ||
    componentType === "trend_list" ||
    componentType === "hot_list" ||
    componentType === "process"
  ) {
    const parts = text
      .split(/\n+|[；;]/)
      .map((item) => item.trim())
      .filter(Boolean);
    ["item_a", "item_b", "item_c"].forEach((key, index) => {
      if (slotSet.has(key) && parts[index]) {
        overrides[key] = parts[index];
      }
    });
    if (Object.keys(overrides).length) return overrides;
  }

  if (
    setFirstAvailable(
      ["text", "body", "content", "paragraph", "description", "summary", "subtitle", "quote", "cta"],
      text
    )
  ) {
    return overrides;
  }
  setFirstAvailable(["title", "section_title", "heading", "headline"], text);
  return overrides;
}

/** 旧资产可能没有插槽或使用自定义插槽名；替换样式时不能用模板示例覆盖正文。 */
export function hydrateTemplateComponentWithText(component: TemplateComponentLike, text: string): string {
  const html = hydrateTemplateComponentHtml(component, buildPreservedTextSlotOverrides(component, text));
  if (!text.trim()) return html;
  const template = document.createElement("template");
  template.innerHTML = html;
  const normalize = (value: string) => value.replace(/\s+/g, "").trim();
  if (normalize(template.content.textContent || "") === normalize(text)) return html;
  const walker = document.createTreeWalker(template.content, NodeFilter.SHOW_TEXT);
  const nodes: Text[] = [];
  let node: Node | null;
  while ((node = walker.nextNode())) {
    if (node.textContent?.trim() && !node.parentElement?.closest("script,style,[data-pip-image-placeholder]")) nodes.push(node as Text);
  }
  const target = nodes.find((entry) => entry.textContent === text) || nodes.reduce<Text | null>((longest, current) =>
    !longest || current.length > longest.length ? current : longest, null);
  if (!target) return "";
  for (const entry of nodes) {
    if (entry === target) { entry.textContent = text; continue; }
    let parent = entry.parentElement;
    entry.remove();
    while (parent?.matches("strong,em,span") && !parent.hasChildNodes()) {
      const empty = parent;
      parent = empty.parentElement;
      empty.remove();
    }
  }
  return template.innerHTML;
}

export function templateAssetComponentOrigin(
  component: TemplateComponentLike | null | undefined
): "system" | "template" {
  const origin = templateComponentOriginValue(component);
  if (origin === "system" || templateComponentId(component).startsWith("synthetic:")) {
    return "system";
  }
  return "template";
}

function templateComponentContainsHeading(
  component: TemplateComponentLike | null | undefined,
  tags?: unknown[]
): boolean {
  const html = templateComponentHtml(component).toLowerCase();
  return (tags || []).some((tag) => new RegExp(`<${String(tag)}\\b`, "i").test(html));
}

function isStreamingHeadingCompatible(
  component: TemplateComponentLike | null | undefined,
  sourceTagName: unknown
): boolean {
  const tagName = String(sourceTagName || "")
    .trim()
    .toLowerCase();
  if (tagName === "h2") {
    return templateComponentContainsHeading(component, ["h1", "h2"]);
  }
  if (tagName === "h3" || tagName === "h4") {
    return (
      templateComponentType(component) === "subsection_header" ||
      templateComponentContainsHeading(component, ["h3", "h4"])
    );
  }
  return true;
}

export function usableTemplateComponents(
  components: unknown = [],
  options: UsableTemplateComponentOptions = {}
): TemplateComponentLike[] {
  const usable = ((Array.isArray(components) ? components : []) as TemplateComponentLike[])
    .map((component) => normalizeTemplateComponentForRuntime(component))
    .filter((component) => {
      const html = templateComponentHtml(component);
      return html && /\{\{\s*[^{}]+?\s*\}\}/.test(html);
    });
  if (options.includeSynthetic) return usable;
  const realComponents = usable.filter((component) => !isSyntheticTemplateComponent(component));
  return realComponents.length ? realComponents : usable;
}

export function findStreamingTemplateComponent(
  components: unknown = [],
  typeCandidates: unknown[] = [],
  sourceTag: unknown = ""
): TemplateComponentLike | null {
  const wantedTypes = new Set((typeCandidates || []).map((item) => String(item || "").trim()).filter(Boolean));
  if (!wantedTypes.size) return null;
  const sourceTagName = String(sourceTag || "")
    .trim()
    .toLowerCase();
  const candidates = usableTemplateComponents(components, { includeSynthetic: true })
    .filter((component) => wantedTypes.has(templateComponentType(component)))
    .sort((left, right) => {
      const leftExact = sourceTagName && templateComponentContainsHeading(left, [sourceTagName]) ? 0 : 1;
      const rightExact = sourceTagName && templateComponentContainsHeading(right, [sourceTagName]) ? 0 : 1;
      if (leftExact !== rightExact) return leftExact - rightExact;
      return Number(isSyntheticTemplateComponent(left)) - Number(isSyntheticTemplateComponent(right));
    });
  if (!candidates.length) return null;
  if (sourceTagName === "h2" || sourceTagName === "h3" || sourceTagName === "h4") {
    const exact = candidates.find((component) => templateComponentContainsHeading(component, [sourceTagName]));
    if (exact) return exact;
    const headingMatch = candidates.find((component) => isStreamingHeadingCompatible(component, sourceTagName));
    if (headingMatch) return headingMatch;
  }
  return candidates[0] || null;
}

export function streamingNodePlainText(node: Node | null | undefined): string {
  if (!node) return "";
  if (node.nodeType === Node.TEXT_NODE) return String(node.textContent || "");
  if (!isDomElement(node)) return "";
  const tagName = String(node.tagName || "").toLowerCase();
  if (tagName === "ul" || tagName === "ol") {
    return Array.from(node.querySelectorAll("li"))
      .map((item) =>
        String(item.textContent || "")
          .replace(/\s+/g, " ")
          .trim()
      )
      .filter(Boolean)
      .join("\n");
  }
  if (tagName === "table") {
    return Array.from(node.querySelectorAll("tr"))
      .map((row) =>
        Array.from(row.querySelectorAll("th,td"))
          .map((cell) =>
            String(cell.textContent || "")
              .replace(/\s+/g, " ")
              .trim()
          )
          .filter(Boolean)
          .join("：")
      )
      .filter(Boolean)
      .join("\n");
  }
  return String(node.textContent || "")
    .replace(/\s+/g, " ")
    .trim();
}

export function streamingComponentTypesForNode(node: unknown): string[] {
  if (!isDomElement(node)) return [];
  const tagName = String(node.tagName || "").toLowerCase();
  const block = String(node.getAttribute("data-template-block") || "")
    .trim()
    .toLowerCase();
  if (block === "quote") return ["quote", "key_point"];
  if (block === "summary")
    return node.querySelector("li") ? ["list_card", "trend_list", "hot_list"] : ["key_point", "paragraph_block"];
  if (block === "lead") return ["paragraph_block", "key_point"];
  if (block === "cta") return ["conclusion", "footer", "key_point"];
  if (block === "cards") return ["list_card", "trend_list", "hot_list", "process"];
  if (block === "compare") return ["data_card", "list_card"];
  if (tagName === "h2") return ["section_header"];
  if (tagName === "h3" || tagName === "h4") return ["subsection_header", "section_header"];
  if (tagName === "blockquote") return ["quote", "key_point", "warning"];
  if (tagName === "table") return ["data_card", "comparison", "chart"];
  if (tagName === "ul" || tagName === "ol") return ["list_card", "trend_list", "hot_list", "process"];
  if (tagName === "p") return ["paragraph_block", "section_card"];
  return [];
}
