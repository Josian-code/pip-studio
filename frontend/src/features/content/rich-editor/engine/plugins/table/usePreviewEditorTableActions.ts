import { ref } from "vue";

type ColorNormalizer = (value: unknown, fallback?: string) => string;
type HeaderTextColorResolver = (backgroundColor: string) => string;
type PreviewEditorTableHtmlOptions = {
  cols?: number | undefined;
  headerColor?: string | undefined;
  normalizeColor?: ColorNormalizer | undefined;
  resolveHeaderTextColor?: HeaderTextColorResolver | undefined;
  rows?: number | undefined;
};
type PreviewEditorTableActionsOptions = {
  insertTableHtml?: ((html: string) => void) | undefined;
  normalizeColor?: ColorNormalizer | undefined;
  resolveHeaderTextColor?: HeaderTextColorResolver | undefined;
};

function clampTableCount(value: unknown, fallback: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, Number(value) || fallback));
}

export function buildPreviewEditorTableHtml(options: PreviewEditorTableHtmlOptions = {}): string {
  const {
    rows = 3,
    cols = 3,
    headerColor = "#f3f8f4",
    normalizeColor = (value) => (value || "#f3f8f4") as string,
    resolveHeaderTextColor = () => "#1d1d1f",
  } = options;
  const safeColor = normalizeColor(headerColor, "#f3f8f4");
  const headerTextColor = resolveHeaderTextColor(safeColor);
  const headerCells = Array.from(
    { length: cols },
    () =>
      `<th data-cell-bg="${safeColor}" data-header-bg="${safeColor}" style="background: ${safeColor}; background-color: ${safeColor}; background-image: none; color: ${headerTextColor}"><p></p></th>`
  ).join("");
  const bodyRows = Array.from({ length: Math.max(0, rows - 1) }, () => {
    const cells = Array.from({ length: cols }, () => "<td><p></p></td>").join("");
    return `<tr>${cells}</tr>`;
  }).join("");
  return `<table><thead><tr>${headerCells}</tr></thead>${bodyRows ? `<tbody>${bodyRows}</tbody>` : ""}</table>`;
}

export function usePreviewEditorTableActions(options: PreviewEditorTableActionsOptions = {}) {
  const {
    insertTableHtml: insertTableHtmlOption,
    normalizeColor: normalizeColorOption,
    resolveHeaderTextColor: resolveHeaderTextColorOption,
  } = options;
  const insertTableHtml = insertTableHtmlOption as (html: string) => void;
  const normalizeColor = normalizeColorOption as ColorNormalizer;
  const resolveHeaderTextColor = resolveHeaderTextColorOption as HeaderTextColorResolver;

  const tableOpen = ref(false);
  const tableRows = ref(3);
  const tableCols = ref(3);
  const tableHeaderColor = ref("#f3f8f4");

  function openTablePicker(): void {
    tableRows.value = 3;
    tableCols.value = 3;
    tableOpen.value = true;
  }

  function setTablePreset(rows: number, cols: number): void {
    tableRows.value = rows;
    tableCols.value = cols;
  }

  function insertPickedTable(): void {
    const rows = clampTableCount(tableRows.value, 3, 1, 12);
    const cols = clampTableCount(tableCols.value, 3, 1, 8);
    const html = buildPreviewEditorTableHtml({
      rows,
      cols,
      headerColor: tableHeaderColor.value,
      normalizeColor,
      resolveHeaderTextColor,
    });
    insertTableHtml(html);
    tableOpen.value = false;
  }

  return {
    tableCols,
    tableHeaderColor,
    tableOpen,
    tableRows,
    insertPickedTable,
    openTablePicker,
    setTablePreset,
  };
}
