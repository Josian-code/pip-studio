import {
  cleanHtmlAttrs,
  createStyleMap,
  type HtmlAttrs,
  parseRawHtmlTag,
  serializeRawHtmlTag,
  serializeStyleMap,
} from "../../core/htmlStyle";
import type { RichEditorNodeAttrs as BaseRichEditorNodeAttrs } from "../../../types";

type RgbColor = {
  r: number;
  g: number;
  b: number;
};
type ColorNormalizer = (value: unknown, fallback?: string) => string;
type HeaderTextColorResolver = (backgroundColor: string) => string;
type TableStyleOptions = {
  normalizeColor?: ColorNormalizer | undefined;
  resolveHeaderTextColor?: HeaderTextColorResolver | undefined;
  rgbToHex?: ((value: unknown) => string) | undefined;
};
interface RichEditorNodeAttrs extends BaseRichEditorNodeAttrs {
  htmlAttrs?: HtmlAttrs | null | undefined;
  rawHTML?: unknown | undefined;
}

export function resolveTableHeaderTextColor(
  backgroundColor: unknown,
  hexToRgb: (value: unknown) => RgbColor | null
): string {
  const rgb = hexToRgb(backgroundColor);
  if (!rgb) return "#1f2d26";
  const brightness = rgb.r * 0.299 + rgb.g * 0.587 + rgb.b * 0.114;
  return brightness >= 186 ? "#1f2d26" : "#ffffff";
}

export function resolveTableGridColor(): string {
  return "#e5e7eb";
}

export function applyTableCellInlineBackground(cell: unknown, color: unknown, options: TableStyleOptions = {}): void {
  const normalizeColor = options.normalizeColor as ColorNormalizer;
  const resolveHeaderTextColor = options.resolveHeaderTextColor as HeaderTextColorResolver;
  if (!(cell instanceof HTMLElement)) return;
  const normalized = normalizeColor(color);
  const isHeaderCell = cell.tagName.toLowerCase() === "th";
  if (normalized) {
    cell.style.background = normalized;
    cell.style.backgroundColor = normalized;
    cell.style.backgroundImage = "none";
    if (isHeaderCell) {
      cell.style.color = resolveHeaderTextColor(normalized);
      cell.style.borderColor = resolveTableGridColor();
    }
    return;
  }
  cell.style.background = "";
  cell.style.backgroundColor = "";
  cell.style.backgroundImage = "";
  if (isHeaderCell) {
    cell.style.color = "";
    cell.style.borderColor = "";
  }
}

export function syncTableElementBorderColor(table: unknown): void {
  if (!(table instanceof HTMLElement)) return;
  table.style.borderColor = resolveTableGridColor();
}

export function buildTableCellNodeAttrs(
  existingAttrs: unknown,
  color: unknown,
  tagName = "td",
  options: TableStyleOptions = {}
): RichEditorNodeAttrs {
  const normalizeColor = options.normalizeColor as ColorNormalizer;
  const resolveHeaderTextColor = options.resolveHeaderTextColor as HeaderTextColorResolver;
  const baseAttrs = (existingAttrs || {}) as RichEditorNodeAttrs;
  const parsed = parseRawHtmlTag(baseAttrs.rawHTML || tagName, tagName);
  const htmlAttrs: HtmlAttrs = { ...(baseAttrs.htmlAttrs || {}), ...parsed.htmlAttrs };
  const styleMap = createStyleMap(htmlAttrs["style"] || "");
  const normalizedColor = normalizeColor(color);
  if (normalizedColor) {
    styleMap.set("background", normalizedColor);
    styleMap.set("background-color", normalizedColor);
    styleMap.set("background-image", "none");
    htmlAttrs["data-cell-bg"] = normalizedColor;
    if ((parsed.tagName || tagName) === "th") {
      styleMap.set("color", resolveHeaderTextColor(normalizedColor));
      styleMap.set("border-color", resolveTableGridColor());
      htmlAttrs["data-header-bg"] = normalizedColor;
    }
  } else {
    styleMap.delete("background");
    styleMap.delete("background-color");
    styleMap.delete("background-image");
    delete htmlAttrs["data-cell-bg"];
    if ((parsed.tagName || tagName) === "th") {
      styleMap.delete("color");
      styleMap.delete("border-color");
      delete htmlAttrs["data-header-bg"];
    } else {
      delete htmlAttrs["data-header-bg"];
    }
  }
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
      ? serializeRawHtmlTag(parsed.tagName || tagName, cleanedHtmlAttrs)
      : null,
  };
}

export function syncTableCellDataset(cell: HTMLElement, color: unknown, options: TableStyleOptions = {}): void {
  const normalizeColor = options.normalizeColor as ColorNormalizer;
  const resolveHeaderTextColor = options.resolveHeaderTextColor as HeaderTextColorResolver;
  const normalized = normalizeColor(color);
  if (normalized) {
    applyTableCellInlineBackground(cell, normalized, { normalizeColor, resolveHeaderTextColor });
    cell.setAttribute("data-cell-bg", normalized);
    if (cell.tagName.toLowerCase() === "th") {
      cell.setAttribute("data-header-bg", normalized);
    }
    return;
  }
  applyTableCellInlineBackground(cell, "", { normalizeColor, resolveHeaderTextColor });
  cell.removeAttribute("data-cell-bg");
  cell.removeAttribute("data-header-bg");
}

export function getTableCellBackgroundColor(cell: unknown, options: TableStyleOptions = {}): string {
  const normalizeColor = options.normalizeColor as ColorNormalizer;
  const rgbToHex = options.rgbToHex as (value: unknown) => string;
  if (!(cell instanceof HTMLElement)) return "";
  const dataColor = normalizeColor(cell.getAttribute("data-cell-bg") || cell.getAttribute("data-header-bg") || "");
  if (dataColor) return dataColor;
  const inline = rgbToHex(cell.style.backgroundColor || "");
  if (inline) return inline;
  return rgbToHex(window.getComputedStyle(cell).backgroundColor || "");
}
