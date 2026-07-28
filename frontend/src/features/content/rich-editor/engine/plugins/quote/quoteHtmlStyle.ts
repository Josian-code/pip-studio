import {
  cleanHtmlAttrs,
  createStyleMap,
  type HtmlAttrs,
  parseRawHtmlTag,
  serializeRawHtmlTag,
  serializeStyleMap,
} from "../../core/htmlStyle";
import type { RichEditorNodeAttrs as BaseRichEditorNodeAttrs } from "../../../types";

type ColorNormalizer = (value: unknown, fallback?: string) => string;
type AccentColorResolver = (color: string) => string;
type QuoteStyleOptions = {
  normalizeColor?: ColorNormalizer | undefined;
  resolveAccentColor?: AccentColorResolver | undefined;
  accentEnabled?: boolean | undefined;
  accentColor?: unknown | undefined;
  rgbToHex?: ((value: unknown) => string) | undefined;
};
interface RichEditorNodeAttrs extends BaseRichEditorNodeAttrs {
  htmlAttrs?: HtmlAttrs | null | undefined;
  rawHTML?: unknown | undefined;
}

export function createQuoteIdentity(): string {
  return `ww-quote-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
}

export function isVisibleQuoteAccentStyle(styleMap: unknown): boolean {
  if (!(styleMap instanceof Map) || !styleMap.size) return false;
  const borderStyle = String(styleMap.get("border-left-style") || "")
    .trim()
    .toLowerCase();
  if (borderStyle && borderStyle !== "none" && borderStyle !== "hidden") {
    return true;
  }
  const borderWidth = String(styleMap.get("border-left-width") || "")
    .trim()
    .toLowerCase();
  if (borderWidth && borderWidth !== "0" && borderWidth !== "0px") {
    return true;
  }
  const borderValue = String(styleMap.get("border-left") || "")
    .trim()
    .toLowerCase();
  return Boolean(borderValue && /\bsolid\b/.test(borderValue) && !/\b0(?:px)?\b/.test(borderValue));
}

function applyQuoteStyleAttributes(
  targetAttrs: RichEditorNodeAttrs,
  styleMap: Map<string, string>,
  color: unknown,
  options: QuoteStyleOptions = {}
): void {
  const normalizeColor = options.normalizeColor as ColorNormalizer;
  const resolveAccentColor = options.resolveAccentColor as AccentColorResolver;
  const normalizedColor = normalizeColor(color);
  const accentEnabled =
    options?.accentEnabled === undefined ? isVisibleQuoteAccentStyle(styleMap) : Boolean(options.accentEnabled);
  if (normalizedColor) {
    const accentColor = normalizeColor(options?.accentColor, resolveAccentColor(normalizedColor));
    styleMap.set("background-color", normalizedColor);
    styleMap.set("padding", styleMap.get("padding") || "12px 16px");
    styleMap.set("border-radius", styleMap.get("border-radius") || "6px");
    styleMap.set("margin", styleMap.get("margin") || "14px 0");
    targetAttrs["data-quote-bg"] = normalizedColor;
    targetAttrs["data-quote-accent"] = accentColor;
    targetAttrs["data-quote-line"] = accentEnabled ? "1" : "0";
    if (accentEnabled) {
      styleMap.set("border-left", `4px solid ${accentColor}`);
    } else {
      styleMap.delete("border-left");
      styleMap.delete("border-left-color");
      styleMap.delete("border-left-style");
      styleMap.delete("border-left-width");
    }
    return;
  }
  styleMap.delete("background-color");
  styleMap.delete("border-left");
  styleMap.delete("border-left-color");
  styleMap.delete("border-left-style");
  styleMap.delete("border-left-width");
  styleMap.delete("padding");
  styleMap.delete("border-radius");
  styleMap.delete("margin");
  delete targetAttrs["data-quote-bg"];
  delete targetAttrs["data-quote-accent"];
  delete targetAttrs["data-quote-line"];
}

export function buildQuoteBlockHtml(rawHtml: unknown, color: unknown, options: QuoteStyleOptions = {}): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(rawHtml || "");
  const blockquote = wrapper.querySelector("blockquote");
  if (!blockquote) {
    throw new Error("没有找到引用块内容");
  }
  const styleMap = createStyleMap(blockquote.getAttribute("style") || "");
  const targetAttrs = {
    "data-quote-bg": blockquote.getAttribute("data-quote-bg") || "",
    "data-quote-accent": blockquote.getAttribute("data-quote-accent") || "",
    "data-quote-line": blockquote.getAttribute("data-quote-line") || "",
  };
  applyQuoteStyleAttributes(targetAttrs, styleMap, color, options);
  for (const [name, value] of Object.entries(targetAttrs)) {
    if (value) {
      blockquote.setAttribute(name, value);
    } else {
      blockquote.removeAttribute(name);
    }
  }
  if (styleMap.size) {
    blockquote.setAttribute("style", serializeStyleMap(styleMap));
  } else {
    blockquote.removeAttribute("style");
  }
  return blockquote.outerHTML;
}

export function getQuoteBackgroundColorFromHtml(rawHtml: unknown, options: QuoteStyleOptions = {}): string {
  const normalizeColor = options.normalizeColor as ColorNormalizer;
  const rgbToHex = options.rgbToHex as (value: unknown) => string;
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(rawHtml || "");
  const blockquote = wrapper.querySelector("blockquote");
  if (!blockquote) return "";
  const dataColor = normalizeColor(blockquote.getAttribute("data-quote-bg") || "");
  if (dataColor) return dataColor;
  const styleMap = createStyleMap(blockquote.getAttribute("style") || "");
  const background = styleMap.get("background-color") || styleMap.get("background") || "";
  return normalizeColor(background) || rgbToHex(background);
}

export function getQuoteAccentColorFromHtml(rawHtml: unknown, options: QuoteStyleOptions = {}): string {
  const normalizeColor = options.normalizeColor as ColorNormalizer;
  const rgbToHex = options.rgbToHex as (value: unknown) => string;
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(rawHtml || "");
  const blockquote = wrapper.querySelector("blockquote");
  if (!blockquote) return "";
  const dataColor = normalizeColor(blockquote.getAttribute("data-quote-accent") || "");
  if (dataColor) return dataColor;
  const styleMap = createStyleMap(blockquote.getAttribute("style") || "");
  const borderColor = styleMap.get("border-left-color") || "";
  if (borderColor) {
    return normalizeColor(borderColor) || rgbToHex(borderColor);
  }
  return rgbToHex(blockquote.style.borderLeftColor || "");
}

export function getQuoteAccentEnabledFromHtml(rawHtml: unknown): boolean {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(rawHtml || "");
  const blockquote = wrapper.querySelector("blockquote");
  if (!blockquote) return false;
  const attrValue = String(blockquote.getAttribute("data-quote-line") || "").trim();
  if (attrValue) return attrValue !== "0";
  const styleMap = createStyleMap(blockquote.getAttribute("style") || "");
  return isVisibleQuoteAccentStyle(styleMap);
}

export function buildQuoteNodeAttrs(
  existingAttrs: unknown,
  color: unknown,
  options: QuoteStyleOptions = {}
): RichEditorNodeAttrs {
  const baseAttrs = (existingAttrs || {}) as RichEditorNodeAttrs;
  const parsed = parseRawHtmlTag(baseAttrs.rawHTML || "blockquote", "blockquote");
  const htmlAttrs: HtmlAttrs = { ...(baseAttrs.htmlAttrs || {}), ...parsed.htmlAttrs };
  htmlAttrs["data-ww-quote-id"] = htmlAttrs["data-ww-quote-id"] || createQuoteIdentity();
  const styleMap = createStyleMap(htmlAttrs["style"] || "");
  applyQuoteStyleAttributes(htmlAttrs, styleMap, color, options);
  if (styleMap.size) {
    htmlAttrs["style"] = serializeStyleMap(styleMap);
  } else {
    delete htmlAttrs["style"];
  }
  const cleanedHtmlAttrs = cleanHtmlAttrs(htmlAttrs);
  return {
    ...baseAttrs,
    htmlAttrs: Object.keys(cleanedHtmlAttrs).length ? cleanedHtmlAttrs : null,
    rawHTML: Object.keys(cleanedHtmlAttrs).length
      ? serializeRawHtmlTag(parsed.tagName || "blockquote", cleanedHtmlAttrs)
      : null,
  };
}
