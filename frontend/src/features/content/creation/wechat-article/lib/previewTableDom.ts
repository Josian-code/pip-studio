import {
  normalizePreviewHexColor,
  previewCssColorToHex,
  resolvePreviewTableGridColor,
  resolvePreviewTableHeaderTextColor,
} from "./previewTheme";

const PREVIEW_TABLE_HEADER_TEXT_DESCENDANT_SELECTOR = "p,span,strong,b,em,i,u,s,a,mark,code,font";
const DEFAULT_TABLE_HEADER_TEXT_COLORS = new Set(["#000000", "#111827", "#1f2937", "#374151"]);

function isDomElement(node: unknown): node is HTMLElement {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

export function applyPreviewTableCellBackground(cell: unknown, color: unknown): void {
  if (!isDomElement(cell)) return;
  const normalized = normalizePreviewHexColor(color);
  const isHeaderCell = String(cell.tagName || "").toLowerCase() === "th";
  if (normalized) {
    cell.style.setProperty("background", normalized);
    cell.style.setProperty("background-color", normalized);
    cell.style.setProperty("background-image", "none");
    if (isHeaderCell) {
      cell.style.setProperty("color", resolvePreviewTableHeaderTextColor(normalized));
      cell.style.setProperty("border-color", resolvePreviewTableGridColor());
    }
    return;
  }
  cell.style.removeProperty("background");
  cell.style.removeProperty("background-color");
  cell.style.removeProperty("background-image");
  if (isHeaderCell) {
    cell.style.removeProperty("color");
    cell.style.removeProperty("border-color");
  }
}

function previewElementBackgroundColorToken(element: unknown): string {
  let current = isDomElement(element) ? element : null;
  while (current) {
    const attrColor = normalizePreviewHexColor(
      current.getAttribute?.("data-header-bg") || current.getAttribute?.("data-cell-bg") || ""
    );
    if (attrColor) return attrColor;
    const inlineColor = previewCssColorToHex(current.style?.getPropertyValue?.("background-color") || "");
    if (inlineColor) return inlineColor;
    const computedColor = previewCssColorToHex(
      current.ownerDocument?.defaultView?.getComputedStyle?.(current)?.backgroundColor || ""
    );
    if (computedColor) return computedColor;
    if (String(current.tagName || "").toLowerCase() === "table") break;
    current = current.parentElement;
  }
  return "";
}

function previewElementHasBackgroundImage(element: unknown): boolean {
  let current = isDomElement(element) ? element : null;
  while (current) {
    const inlineImage = String(current.style?.getPropertyValue?.("background-image") || "").trim();
    const computedImage = String(
      current.ownerDocument?.defaultView?.getComputedStyle?.(current)?.backgroundImage || ""
    ).trim();
    if ((inlineImage && inlineImage !== "none") || (computedImage && computedImage !== "none")) return true;
    if (String(current.tagName || "").toLowerCase() === "table") break;
    current = current.parentElement;
  }
  return false;
}

function cleanupEmptyStyleAttribute(node: unknown): void {
  if (!isDomElement(node)) return;
  if (!String(node.getAttribute("style") || "").trim()) {
    node.removeAttribute("style");
  }
}

function resolvePreviewTableHeaderCellTextColor(cell: unknown): string {
  if (!isDomElement(cell)) return "";
  if (cell.getAttribute("data-header-theme") === "1") return "#ffffff";
  if (previewElementHasBackgroundImage(cell)) return "#ffffff";
  const background = previewElementBackgroundColorToken(cell);
  if (background) return resolvePreviewTableHeaderTextColor(background);
  const inlineColor = String(cell.style?.getPropertyValue?.("color") || "").trim();
  if (inlineColor) return inlineColor;
  const computedColor = previewCssColorToHex(cell.ownerDocument?.defaultView?.getComputedStyle?.(cell)?.color || "");
  return computedColor && !DEFAULT_TABLE_HEADER_TEXT_COLORS.has(computedColor) ? computedColor : "";
}

export function normalizePreviewTableHeaderTextStyles(root: unknown): void {
  if (!isDomElement(root)) return;
  const tagName = String(root.tagName || "").toLowerCase();
  const table =
    tagName === "table"
      ? root
      : root.closest?.("table") || root.querySelector?.("table") || (tagName === "th" ? root.closest?.("table") : null);
  const headers =
    tagName === "th"
      ? [root]
      : isDomElement(table)
        ? Array.from(table.querySelectorAll("th"))
        : Array.from(root.querySelectorAll?.("th") || []);
  headers.forEach((cell) => {
    if (!isDomElement(cell)) return;
    const color = resolvePreviewTableHeaderCellTextColor(cell);
    if (color) {
      cell.style.setProperty("color", color);
    }
    cell.querySelectorAll(PREVIEW_TABLE_HEADER_TEXT_DESCENDANT_SELECTOR).forEach((child) => {
      if (!isDomElement(child)) return;
      child.style.removeProperty("color");
      child.style.removeProperty("-webkit-text-fill-color");
      child.removeAttribute("color");
      cleanupEmptyStyleAttribute(child);
    });
  });
}

export function syncPreviewTableBorderColor(table: unknown): void {
  if (!isDomElement(table)) return;
  table.style.setProperty("border-color", resolvePreviewTableGridColor());
}

export function normalizePreviewTableGrid(root: unknown): void {
  const node = root as {
    nodeType?: unknown | undefined;
    ownerDocument?: Document | undefined;
    querySelectorAll?: Document["querySelectorAll"] | undefined;
  };
  const scope = node?.nodeType === 9 ? node : node?.ownerDocument || node;
  if (!scope?.querySelectorAll) return;
  const gridColor = resolvePreviewTableGridColor();
  scope.querySelectorAll("table").forEach((table) => {
    if (!isDomElement(table)) return;
    table.style.setProperty("width", "100%");
    table.style.setProperty("border-collapse", "separate", "important");
    table.style.setProperty("border-spacing", "0", "important");
    table.style.setProperty("table-layout", "fixed");
    table.style.setProperty("border", `1px solid ${gridColor}`, "important");
    table.style.setProperty("border-radius", "10px");
    table.style.setProperty("overflow", "hidden");

    const rows = Array.from((table as HTMLTableElement).rows || []);
    rows.forEach((row) => {
      const cells = Array.from(row.cells || []);
      cells.forEach((cell) => {
        cell.style.setProperty("border", "0", "important");
        cell.style.setProperty("border-right", `1px solid ${gridColor}`, "important");
        cell.style.setProperty("border-bottom", `1px solid ${gridColor}`, "important");
        cell.style.setProperty("box-sizing", "border-box");
        cell.style.setProperty("vertical-align", "middle");
      });
      const lastCell = cells[cells.length - 1];
      if (lastCell) {
        lastCell.style.setProperty("border-right", "0", "important");
      }
    });

    const lastRow = rows[rows.length - 1];
    Array.from(lastRow?.cells || []).forEach((cell) => {
      cell.style.setProperty("border-bottom", "0", "important");
    });
  });
}
