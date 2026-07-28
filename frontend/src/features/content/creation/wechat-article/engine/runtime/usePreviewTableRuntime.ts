import { TABLE_HEADER_THEME_VALUE } from "../../config";
import { isDomElement } from "../../lib/dom";
import { previewNodeText } from "../../lib/previewAiContext";
import { buildPreviewPickedTableHtml, previewTableCellParagraphHtml } from "../../lib/previewTable";
import {
  applyPreviewTableCellBackground,
  normalizePreviewTableHeaderTextStyles,
  syncPreviewTableBorderColor,
} from "../../lib/previewTableDom";
import { normalizePreviewHexColor } from "../../lib/previewTheme";

type RefLike<T = unknown> = {
  value: T;
};

type PreviewTableState = {
  previewCustomTableHeaderColor: RefLike<unknown>;
  previewTableCols: RefLike<unknown>;
  previewTableHeaderColor: RefLike<unknown>;
  previewTableOpen: RefLike<boolean>;
  previewTableRows: RefLike<unknown>;
};

export type PreviewTableInsertOptions = {
  getTableThemeGradient?: (() => unknown) | undefined;
  insertPreviewHtmlAtTargetIndex?: ((html: string, targetIndex: unknown, message: string) => boolean) | undefined;
  rememberPreviewInsertTargetIndex?: (() => unknown) | undefined;
  resolvePreviewInsertTargetIndex?: (() => unknown) | undefined;
  state?: Partial<PreviewTableState> | undefined;
};

type InlineState = {
  activeCell?: unknown | undefined;
};

type NotifyLike = {
  info?: ((message: string) => void) | undefined;
};

interface PreviewInlineFocusOptions {
  [key: string]: unknown;
  placeCaret?: boolean | undefined;
}

export type PreviewTableFormattingOptions = {
  customTableHeaderColor?: RefLike<unknown> | undefined;
  focusPreviewEditableNode?: ((node: unknown, options?: PreviewInlineFocusOptions) => unknown) | undefined;
  getInlineEditNode?: (() => unknown) | undefined;
  getTableThemeGradient?: (() => unknown) | undefined;
  inlineState?: InlineState | undefined;
  notify?: NotifyLike | undefined;
  rememberPreviewInlineSelection?: ((node: unknown, activeCell?: unknown) => unknown) | undefined;
  tableHeaderColor?: RefLike<unknown> | undefined;
  tableHeaderThemeValue?: unknown | undefined;
};

function fallbackRef<T>(value: T): RefLike<T> {
  return { value };
}

function asHtmlElement(node: unknown): HTMLElement | null {
  return isDomElement(node) ? (node as HTMLElement) : null;
}

export function usePreviewTableInsertActions(options: PreviewTableInsertOptions = {}) {
  const {
    state,
    rememberPreviewInsertTargetIndex,
    resolvePreviewInsertTargetIndex,
    insertPreviewHtmlAtTargetIndex,
    getTableThemeGradient,
  } = options;
  const {
    previewTableOpen,
    previewTableRows,
    previewTableCols,
    previewTableHeaderColor,
    previewCustomTableHeaderColor,
  } = state || {};
  const tableOpen = previewTableOpen || fallbackRef(false);
  const tableRows = previewTableRows || fallbackRef(3);
  const tableCols = previewTableCols || fallbackRef(3);
  const tableHeaderColor = previewTableHeaderColor || fallbackRef(TABLE_HEADER_THEME_VALUE);
  const customTableHeaderColor = previewCustomTableHeaderColor || fallbackRef("");
  const rememberInsertTarget = rememberPreviewInsertTargetIndex || (() => {});
  const resolveInsertTarget = resolvePreviewInsertTargetIndex || (() => null);
  const insertHtmlAtTarget = insertPreviewHtmlAtTargetIndex || (() => false);
  const tableThemeGradient = getTableThemeGradient || (() => "");

  function openPreviewTablePicker() {
    rememberInsertTarget();
    tableRows.value = 3;
    tableCols.value = 3;
    tableHeaderColor.value = TABLE_HEADER_THEME_VALUE;
    tableOpen.value = true;
    return true;
  }

  function insertPickedPreviewTable() {
    const rows = Math.max(1, Math.min(12, Number(tableRows.value) || 3));
    const cols = Math.max(1, Math.min(8, Number(tableCols.value) || 3));
    if (tableHeaderColor.value && tableHeaderColor.value !== TABLE_HEADER_THEME_VALUE) {
      customTableHeaderColor.value = tableHeaderColor.value;
    }
    const inserted = insertHtmlAtTarget(
      buildPreviewPickedTableHtml(rows, cols, tableHeaderColor.value, {
        themeGradient: tableThemeGradient(),
      }),
      resolveInsertTarget(),
      "表格已插入"
    );
    if (inserted) {
      tableOpen.value = false;
    }
    return inserted;
  }

  return {
    insertPickedPreviewTable,
    openPreviewTablePicker,
  };
}

export function usePreviewTableFormattingActions(options: PreviewTableFormattingOptions = {}) {
  const inlineState = options.inlineState || {};
  const customTableHeaderColor = options.customTableHeaderColor;
  const tableHeaderColor = options.tableHeaderColor;
  const tableHeaderThemeValue = options.tableHeaderThemeValue || "";
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getTableThemeGradient = options.getTableThemeGradient || (() => "");
  const rememberPreviewInlineSelection = options.rememberPreviewInlineSelection || (() => false);
  const focusPreviewEditableNode = options.focusPreviewEditableNode || (() => false);
  const notify = options.notify;

  function getSelectedTableCells(node: unknown = getInlineEditNode()) {
    if (!isDomElement(node)) return [];
    const doc = node.ownerDocument;
    const cells = new Set<Element>();
    const selection = doc.getSelection?.();
    try {
      if (selection?.rangeCount) {
        const range = selection.getRangeAt(0);
        const table =
          String(node.tagName || "").toLowerCase() === "table"
            ? node
            : node.closest?.("table") || node.querySelector?.("table");
        table?.querySelectorAll?.("td, th")?.forEach((cell) => {
          try {
            if (range.intersectsNode(cell)) cells.add(cell);
          } catch {
            // Selection APIs can reject detached or browser-owned nodes.
          }
        });
      }
    } catch {
      // Ignore selection errors and fall back to active cell.
    }
    const activeNode = selection?.anchorNode || selection?.focusNode || null;
    const activeElement = activeNode?.nodeType === Node.TEXT_NODE ? activeNode.parentElement : activeNode;
    const activeCell = isDomElement(activeElement) ? activeElement.closest?.("td, th") : null;
    if (isDomElement(activeCell)) cells.add(activeCell);
    const nodeCell = node.closest?.("td, th");
    if (isDomElement(nodeCell)) cells.add(nodeCell);
    if (isDomElement(inlineState.activeCell)) cells.add(inlineState.activeCell);
    return Array.from(cells).filter((cell) => isDomElement(cell));
  }

  function resolveEditableTable(node: unknown) {
    if (!isDomElement(node)) return null;
    return String(node.tagName || "").toLowerCase() === "table"
      ? node
      : node.closest?.("table") || node.querySelector?.("table");
  }

  function applyTableCellColor(value: unknown) {
    const color = normalizePreviewHexColor(value);
    const node = getInlineEditNode();
    if (!color || !isDomElement(node)) return false;
    const table = resolveEditableTable(node);
    if (!isDomElement(table)) {
      notify?.info?.("先点击表格单元格，或点击整张表格。");
      return false;
    }
    if (customTableHeaderColor) customTableHeaderColor.value = color;
    const cells = getSelectedTableCells(node);
    const targets = cells.length ? cells : Array.from(table.querySelectorAll("th"));
    targets.forEach((cell) => {
      applyPreviewTableCellBackground(cell, color);
      cell.setAttribute("data-cell-bg", color);
      if (String(cell.tagName || "").toLowerCase() === "th") {
        cell.setAttribute("data-header-bg", color);
      }
    });
    normalizePreviewTableHeaderTextStyles(table);
    syncPreviewTableBorderColor(table);
    inlineState.activeCell = targets[0] || inlineState.activeCell;
    rememberPreviewInlineSelection(node, inlineState.activeCell);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  function applyTableHeaderTheme() {
    const node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const table = resolveEditableTable(node);
    if (!isDomElement(table)) {
      notify?.info?.("先点击表格单元格，或点击整张表格。");
      return false;
    }
    const selectedHeaderCells = getSelectedTableCells(node).filter(
      (cell) => String(cell.tagName || "").toLowerCase() === "th"
    );
    const targets = selectedHeaderCells.length ? selectedHeaderCells : Array.from(table.querySelectorAll("th"));
    if (!targets.length) {
      notify?.info?.("当前表格没有表头。");
      return false;
    }
    targets.forEach((cell) => {
      applyPreviewTableCellBackground(cell, "");
      cell.removeAttribute("data-cell-bg");
      cell.removeAttribute("data-header-bg");
      cell.setAttribute("data-header-theme", "1");
      asHtmlElement(cell)?.style.setProperty("color", "#ffffff");
    });
    const thead = table.querySelector("thead");
    if (thead) {
      thead.style.setProperty("background", String(getTableThemeGradient() || ""));
      thead.style.setProperty("color", "#ffffff");
    }
    normalizePreviewTableHeaderTextStyles(table);
    if (tableHeaderColor) tableHeaderColor.value = tableHeaderThemeValue;
    syncPreviewTableBorderColor(table);
    inlineState.activeCell = targets[0] || inlineState.activeCell;
    rememberPreviewInlineSelection(node, inlineState.activeCell);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  function clearTableFormatting(node: unknown = getInlineEditNode()) {
    if (!isDomElement(node)) return false;
    const targets = getSelectedTableCells(node).length
      ? getSelectedTableCells(node)
      : Array.from(node.querySelectorAll("td, th"));
    targets.forEach((cell) => {
      applyPreviewTableCellBackground(cell, "");
      cell.removeAttribute("data-cell-bg");
      cell.removeAttribute("data-header-bg");
      const cellText = previewNodeText(cell);
      cell.innerHTML = previewTableCellParagraphHtml(cellText);
    });
    normalizePreviewTableHeaderTextStyles(node);
    syncPreviewTableBorderColor(node);
    inlineState.activeCell = targets[0] || inlineState.activeCell;
    rememberPreviewInlineSelection(node, inlineState.activeCell);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  return {
    applyTableCellColor,
    applyTableHeaderTheme,
    clearTableFormatting,
    getSelectedTableCells,
  };
}
