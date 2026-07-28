import { TABLE_HEADER_THEME_VALUE } from "../config";
import { normalizePreviewHexColor, resolvePreviewTableHeaderTextColor } from "./previewTheme";

type PreviewTableCellOptions = {
  background?: unknown | undefined;
  theme?: unknown | undefined;
};

type PreviewPickedTableOptions = {
  themeGradient?: unknown | undefined;
};

function escapeHtml(text: unknown): string {
  return String(text || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function normalizePreviewPlainTextHtml(text: unknown): string {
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

export function previewTableCellParagraphHtml(text: unknown = ""): string {
  const content = String(text || "").trim() ? normalizePreviewPlainTextHtml(text) : "<br>";
  return `<p style="margin: 0; min-height: 24px; line-height: 24px;">${content}</p>`;
}

function previewTableCellHtml(tagName: unknown, options: PreviewTableCellOptions = {}): string {
  const tag = tagName === "th" ? "th" : "td";
  const background = normalizePreviewHexColor(options.background || "");
  const isHeader = tag === "th";
  const baseStyle = [
    "padding: 10px 14px",
    "min-height: 44px",
    "height: 44px",
    "border: 1px solid #d0d5dd",
    "vertical-align: middle",
    "box-sizing: border-box",
  ];
  const attrs: string[] = [];
  if (isHeader && options.theme) {
    attrs.push('data-header-theme="1"');
    baseStyle.push("color: #ffffff");
  }
  if (background) {
    attrs.push(`data-cell-bg="${background}"`);
    if (isHeader) attrs.push(`data-header-bg="${background}"`);
    baseStyle.push(`background: ${background}`);
    baseStyle.push(`background-color: ${background}`);
    baseStyle.push("background-image: none");
    if (isHeader) baseStyle.push(`color: ${resolvePreviewTableHeaderTextColor(background)}`);
  }
  return `<${tag}${attrs.length ? ` ${attrs.join(" ")}` : ""} style="${baseStyle.join("; ")}">${previewTableCellParagraphHtml()}</${tag}>`;
}

export function buildPreviewPickedTableHtml(
  rows: unknown,
  cols: unknown,
  headerColor: unknown,
  options: PreviewPickedTableOptions = {}
): string {
  const rowCount = Math.max(1, Number(rows) || 1);
  const colCount = Math.max(1, Number(cols) || 1);
  const useThemeHeader = !headerColor || headerColor === TABLE_HEADER_THEME_VALUE;
  const safeColor = normalizePreviewHexColor(headerColor || "");
  const bodyRows = Array.from({ length: Math.max(0, rowCount - 1) }, () => {
    const cells = Array.from({ length: colCount }, () => previewTableCellHtml("td")).join("");
    return `<tr>${cells}</tr>`;
  }).join("");

  if (useThemeHeader) {
    const themeGradient = options.themeGradient || "linear-gradient(135deg, #5e5ce6 0%, #5e5ce6 100%)";
    const headerCells = Array.from({ length: colCount }, () => previewTableCellHtml("th", { theme: true })).join("");
    return `<table style="width: 100%; border-collapse: collapse; border-spacing: 0; table-layout: fixed; margin: 20px 0; border: 1px solid #d0d5dd;"><thead style="background: ${themeGradient}; color: #ffffff;"><tr>${headerCells}</tr></thead>${bodyRows ? `<tbody>${bodyRows}</tbody>` : ""}</table>`;
  }

  const headerCells = Array.from({ length: colCount }, () =>
    previewTableCellHtml("th", { background: safeColor })
  ).join("");
  return `<table style="width: 100%; border-collapse: collapse; border-spacing: 0; table-layout: fixed; margin: 20px 0; border: 1px solid #d0d5dd;"><thead><tr>${headerCells}</tr></thead>${bodyRows ? `<tbody>${bodyRows}</tbody>` : ""}</table>`;
}
