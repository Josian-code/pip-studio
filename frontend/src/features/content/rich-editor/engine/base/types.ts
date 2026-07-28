export type RichEditorSelectOption = {
  label?: unknown | undefined;
  value?: unknown | undefined;
};

export type RichEditorColorPreset = RichEditorSelectOption;

export type RichEditorQuotePreset = RichEditorColorPreset & {
  accent?: unknown | undefined;
};

export type RichEditorListStyleOption = RichEditorSelectOption & {
  marker?: unknown | undefined;
};

export type RichEditorTableColorPreset = RichEditorColorPreset & {
  theme?: boolean | undefined;
};

export type RichEditorToolbarCommand =
  | "undo"
  | "redo"
  | "bold"
  | "italic"
  | "underline"
  | "strike"
  | "code"
  | "align-left"
  | "align-center"
  | "align-right"
  | "quote"
  | "link"
  | "unlink"
  | "image"
  | "table"
  | "divider"
  | "clear"
  | "ai-polish"
  | "ai-expand"
  | "ai-shorten";

export type RichEditorToolbarPalette = "text" | "highlight" | "list" | "quote" | "table";

export function inputValueFromEvent(event: Event): string {
  return String((event.target as HTMLInputElement | HTMLSelectElement | null)?.value || "");
}

export function checkedFromEvent(event: Event): boolean {
  return Boolean((event.target as HTMLInputElement | null)?.checked);
}

export function optionString(value: unknown): string {
  return String(value ?? "");
}
