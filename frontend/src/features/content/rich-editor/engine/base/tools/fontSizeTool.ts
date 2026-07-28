export const richEditorFontSizeOptions: string[] = [
  "12px",
  "14px",
  "15px",
  "16px",
  "17px",
  "18px",
  "20px",
  "22px",
  "24px",
  "26px",
  "28px",
  "30px",
  "32px",
  "34px",
  "36px",
];

export function normalizeRichEditorFontSize(value: unknown): string {
  const raw = String(value || "").trim();
  if (!raw) return "";
  const match = raw.match(/^(\d+(?:\.\d+)?)\s*px$/i) || raw.match(/^(\d+(?:\.\d+)?)/);
  if (!match) return "";
  const numeric = Number.parseFloat(match[1] || "");
  if (!Number.isFinite(numeric) || numeric <= 0) return "";
  const rounded = Math.round(numeric * 10) / 10;
  return `${Number.isInteger(rounded) ? rounded : rounded.toFixed(1)}px`;
}

export function mergedRichEditorFontSizeOptions(currentValue: unknown, options = richEditorFontSizeOptions): string[] {
  const current = normalizeRichEditorFontSize(currentValue);
  if (!current || options.includes(current)) return options;
  return [...options, current].sort((left, right) => Number.parseFloat(left) - Number.parseFloat(right));
}
