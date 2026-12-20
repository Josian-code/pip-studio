import { computed } from "vue";

import {
  createRichEditorTableHeaderPresets,
  mergedRichEditorFontSizeOptions,
  richEditorBlockFormatOptions,
  richEditorFontSizeOptions,
  richEditorHeadingTags,
  richEditorHighlightPresets,
  richEditorListStyleOptions,
  richEditorQuoteBgPresets,
  richEditorTextColorPresets,
} from "@/features/content/rich-editor";
import { TABLE_HEADER_THEME_VALUE } from "../../config";
import { isDomElement } from "../../lib/dom";
import { normalizePreviewHexColor, resolvePreviewThemeQuoteDefaults } from "../../lib/previewTheme";
import { normalizePreviewFontSize } from "../../lib/previewToolbarMarkup";

type RefLike<T = unknown> = {
  value: T;
};

type NotifyLike = {
  info?: ((message: string) => unknown) | undefined;
};

type ThemeColors = {
  primary?: unknown | undefined;
  quote_bg?: unknown | undefined;
  quote_border?: unknown | undefined;
  secondary?: unknown | undefined;
};

type QuoteStylePayload = {
  accent: unknown;
  accentEnabled: unknown;
  background: string;
};

type QuotePreset = {
  accent?: unknown | undefined;
  label?: unknown | undefined;
  value?: string | undefined;
};

type SelectInteractionOptions = {
  restore?: boolean | undefined;
};

export type PreviewToolbarLinkRequest = {
  initialHref: string;
  submit: (href: string) => boolean;
};

export type PreviewToolbarCommandActionsOptions = {
  applyFontSize?: ((value: string) => boolean) | undefined;
  applyListStyle?: ((value: string) => boolean) | undefined;
  applyQuoteAccent?: ((value: string) => boolean) | undefined;
  applyQuoteAccentEnabled?: ((value: string) => boolean) | undefined;
  applyQuoteBackground?: ((value: string) => boolean) | undefined;
  applyTableCellColor?: ((value: string) => boolean) | undefined;
  applyTableHeaderTheme?: (() => boolean) | undefined;
  applyLink?: ((href: string) => boolean) | undefined;
  clearFormatting?: (() => boolean) | undefined;
  commitEdit?: (() => boolean) | undefined;
  copyArticleContent?: (() => unknown) | undefined;
  downloadArticleContent?: (() => unknown) | undefined;
  focusEditableNode?: ((node: Element, options?: { placeCaret?: boolean }) => boolean) | undefined;
  getInlineEditNode?: (() => unknown) | undefined;
  insertDividerAfterCurrent?: (() => boolean) | undefined;
  isEnabled?: (() => boolean) | undefined;
  notify?: NotifyLike | undefined;
  openAi?: ((operation: string) => boolean) | undefined;
  openImageDialog?: (() => boolean) | undefined;
  openTablePicker?: (() => boolean) | undefined;
  requestLinkHref?: ((request: PreviewToolbarLinkRequest) => boolean) | undefined;
  restoreSelection?: ((node: Element) => void) | undefined;
  runRedo?: (() => boolean) | undefined;
  runUndo?: (() => boolean) | undefined;
  setBlockTag?: ((tag: string) => boolean) | undefined;
  splitSelectionIntoBlock?: ((tag: string) => boolean) | undefined;
  toggleBlockTag?: ((tag: string) => boolean) | undefined;
  toggleInlineCode?: (() => boolean) | undefined;
  toggleListBlock?: ((tag: string, style: string) => boolean) | undefined;
  toggleQuoteBlock?: (() => boolean) | undefined;
  unlinkSelection?: (() => boolean) | undefined;
};

export type PreviewToolbarHandlersOptions = {
  applyQuoteStyle?: ((payload: QuoteStylePayload) => boolean) | undefined;
  closePalette?: (() => void) | undefined;
  customHighlightColor?: RefLike | undefined;
  customQuoteAccentColor?: RefLike | undefined;
  customQuoteBgColor?: RefLike | undefined;
  customTextColor?: RefLike | undefined;
  endSelectInteraction?: ((options?: SelectInteractionOptions) => void) | undefined;
  quoteAccentEnabled?: RefLike | undefined;
  quoteAccentForBackground?: ((background: string) => unknown) | undefined;
  runCommand?: ((command: string, value?: string) => boolean) | undefined;
  tableHeaderThemeValue?: string | undefined;
  toolbarFontSizeValue?: RefLike | undefined;
};

export type PreviewToolbarOptionsOptions = {
  getPreviewDoc?: (() => unknown) | undefined;
  previewToolbarFontSizeValue?: RefLike | undefined;
  selectedTemplateThemeColors?: RefLike<ThemeColors | null | undefined>;
};

function controlValue(input: unknown, fallback = ""): string {
  const eventValue =
    typeof input === "object" && input !== null ? (input as { target?: { value?: unknown } }).target?.value : undefined;
  return String(eventValue ?? input ?? fallback).trim() || fallback;
}

function fontSizeSelectOptions(values: string[]) {
  return values.map((value) => ({
    label: value,
    value,
  }));
}

export function usePreviewToolbarCommandActions(options: PreviewToolbarCommandActionsOptions = {}) {
  const isEnabled = options.isEnabled || (() => false);
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const notify = options.notify;
  const restoreSelection = options.restoreSelection || (() => {});
  const focusEditableNode = options.focusEditableNode || (() => false);

  const actions = {
    applyFontSize: options.applyFontSize || (() => false),
    applyListStyle: options.applyListStyle || (() => false),
    applyQuoteAccent: options.applyQuoteAccent || (() => false),
    applyQuoteAccentEnabled: options.applyQuoteAccentEnabled || (() => false),
    applyQuoteBackground: options.applyQuoteBackground || (() => false),
    applyTableCellColor: options.applyTableCellColor || (() => false),
    applyTableHeaderTheme: options.applyTableHeaderTheme || (() => false),
    applyLink: options.applyLink || (() => false),
    clearFormatting: options.clearFormatting || (() => false),
    commitEdit: options.commitEdit || (() => false),
    copyArticleContent: options.copyArticleContent || (() => {}),
    downloadArticleContent: options.downloadArticleContent || (() => {}),
    insertDividerAfterCurrent: options.insertDividerAfterCurrent || (() => false),
    openAi: options.openAi || (() => false),
    openImageDialog: options.openImageDialog || (() => false),
    openTablePicker: options.openTablePicker || (() => false),
    requestLinkHref: options.requestLinkHref || (() => false),
    runRedo: options.runRedo || (() => false),
    runUndo: options.runUndo || (() => false),
    setBlockTag: options.setBlockTag || (() => false),
    splitSelectionIntoBlock: options.splitSelectionIntoBlock || (() => false),
    toggleBlockTag: options.toggleBlockTag || (() => false),
    toggleInlineCode: options.toggleInlineCode || (() => false),
    toggleListBlock: options.toggleListBlock || (() => false),
    toggleQuoteBlock: options.toggleQuoteBlock || (() => false),
    unlinkSelection: options.unlinkSelection || (() => false),
  };

  function runCommand(command: string, value = ""): boolean {
    if (!isEnabled()) return false;
    if (command === "undo") {
      return actions.runUndo();
    }
    if (command === "redo") {
      return actions.runRedo();
    }
    if (command === "image") {
      return actions.openImageDialog();
    }
    if (command === "table") {
      return actions.openTablePicker();
    }
    if (command === "copy-article") {
      actions.copyArticleContent();
      return true;
    }
    if (command === "download-article") {
      actions.downloadArticleContent();
      return true;
    }

    const node = getInlineEditNode();
    if (!isDomElement(node)) {
      notify?.info?.(command === "ai-assistant" ? "请先在一段正文中选中要改写的文字。" : "先点击生成结果预览里要编辑的段落");
      return false;
    }

    const doc = node.ownerDocument;
    restoreSelection(node);
    const applyLinkHref = (hrefValue: string): boolean => {
      const href = String(hrefValue || "").trim();
      if (!href) return false;
      restoreSelection(node);
      if (actions.applyLink(href)) {
        return true;
      }
      doc.execCommand?.("createLink", false, href);
      focusEditableNode(node, { placeCaret: false });
      return true;
    };
    switch (command) {
      case "heading":
        if (value === "paragraph") {
          if (actions.splitSelectionIntoBlock("p")) {
            return true;
          }
          return actions.setBlockTag("p");
        }
        if (value) {
          if (actions.splitSelectionIntoBlock(value)) {
            return true;
          }
          return actions.setBlockTag(value);
        }
        return false;
      case "quote":
        return actions.toggleQuoteBlock();
      case "bullet":
        return actions.toggleListBlock("ul", "disc");
      case "ordered":
        return actions.toggleListBlock("ol", "decimal");
      case "list-style":
        return actions.applyListStyle(value);
      case "font-size":
        return actions.applyFontSize(value);
      case "underline":
        doc.execCommand?.("underline", false);
        break;
      case "align-left":
        doc.execCommand?.("justifyLeft", false);
        break;
      case "align-center":
        doc.execCommand?.("justifyCenter", false);
        break;
      case "align-right":
        doc.execCommand?.("justifyRight", false);
        break;
      case "text-color":
        if (!value) return false;
        doc.execCommand?.("foreColor", false, value);
        break;
      case "highlight":
        if (!value) return false;
        doc.execCommand?.("hiliteColor", false, value);
        break;
      case "quote-bg":
        return actions.applyQuoteBackground(value);
      case "quote-accent":
        return actions.applyQuoteAccent(value);
      case "quote-accent-toggle":
        return actions.applyQuoteAccentEnabled(value);
      case "table-cell-bg":
        return actions.applyTableCellColor(value);
      case "table-header-theme":
        return actions.applyTableHeaderTheme();
      case "link": {
        if (value) {
          return applyLinkHref(value);
        }
        return actions.requestLinkHref({
          initialHref: "https://",
          submit: applyLinkHref,
        });
      }
      case "unlink":
        return actions.unlinkSelection();
      case "divider":
        return actions.insertDividerAfterCurrent();
      case "code":
        return actions.toggleInlineCode();
      case "code-block":
        return actions.toggleBlockTag("pre");
      case "ai-assistant":
        return actions.openAi("assistant");
      case "ai-polish":
        return actions.openAi("polish");
      case "ai-expand":
        return actions.openAi("expand");
      case "ai-shorten":
        return actions.openAi("shorten");
      case "save":
        return actions.commitEdit();
      case "clear":
        return actions.clearFormatting();
      case "bold":
        doc.execCommand?.("bold", false);
        break;
      case "italic":
        doc.execCommand?.("italic", false);
        break;
      case "strike":
        doc.execCommand?.("strikeThrough", false);
        break;
      default:
        return false;
    }
    focusEditableNode(node, { placeCaret: false });
    return true;
  }

  return {
    runCommand,
  };
}

export function usePreviewToolbarHandlers(options: PreviewToolbarHandlersOptions = {}) {
  const runCommand = options.runCommand || (() => false);
  const applyQuoteStyle = options.applyQuoteStyle || (() => false);
  const quoteAccentForBackground = options.quoteAccentForBackground || (() => "");
  const endSelectInteraction = options.endSelectInteraction || (() => {});
  const closePalette = options.closePalette || (() => {});
  const customTextColor = options.customTextColor;
  const customHighlightColor = options.customHighlightColor;
  const customQuoteBgColor = options.customQuoteBgColor;
  const customQuoteAccentColor = options.customQuoteAccentColor;
  const quoteAccentEnabled = options.quoteAccentEnabled;
  const toolbarFontSizeValue = options.toolbarFontSizeValue;
  const tableHeaderThemeValue = options.tableHeaderThemeValue || "";

  function handleHeadingChange(input: unknown) {
    const nextValue = controlValue(input, "paragraph");
    const ok = runCommand("heading", nextValue);
    endSelectInteraction({ restore: ok });
  }

  function applyFontSize(value: unknown) {
    const size = normalizePreviewFontSize(value);
    if (!size) return false;
    const ok = runCommand("font-size", size);
    if (ok && toolbarFontSizeValue) toolbarFontSizeValue.value = size;
    return ok;
  }

  function handleFontSizeChange(input: unknown) {
    const nextValue = normalizePreviewFontSize(controlValue(input));
    const ok = applyFontSize(nextValue);
    endSelectInteraction({ restore: ok });
  }

  function applyListStyle(value: string) {
    const ok = runCommand("list-style", value);
    if (ok) closePalette();
    return ok;
  }

  function applyTextColor(value: unknown) {
    const color = String(value || "").trim();
    if (!color) return false;
    if (customTextColor) customTextColor.value = color;
    const ok = runCommand("text-color", color);
    if (ok) closePalette();
    return ok;
  }

  function applyHighlightColor(value: unknown) {
    const color = String(value || "").trim();
    if (!color) return false;
    if (customHighlightColor) customHighlightColor.value = color;
    const ok = runCommand("highlight", color);
    if (ok) closePalette();
    return ok;
  }

  function pickQuoteBackground(value: unknown) {
    const background = String(value || "").trim();
    if (!background) return false;
    if (customQuoteBgColor) customQuoteBgColor.value = background;
    const ok = runCommand("quote-bg", background);
    if (ok) closePalette();
    return ok;
  }

  function pickQuotePreset(preset: QuotePreset | null | undefined) {
    if (!preset?.value) return false;
    if (customQuoteBgColor) customQuoteBgColor.value = preset.value;
    const accent = preset.accent || quoteAccentForBackground(preset.value);
    if (customQuoteAccentColor) customQuoteAccentColor.value = accent;
    const ok = applyQuoteStyle({
      background: preset.value,
      accent,
      accentEnabled: quoteAccentEnabled?.value,
    });
    if (ok) closePalette();
    return ok;
  }

  function pickQuoteAccent(value: unknown) {
    const accent = String(value || "").trim();
    if (!accent) return false;
    if (customQuoteAccentColor) customQuoteAccentColor.value = accent;
    const ok = runCommand("quote-accent", accent);
    if (ok) closePalette();
    return ok;
  }

  function pickQuoteAccentEnabled(value: unknown) {
    const enabled = Boolean(value);
    if (quoteAccentEnabled) quoteAccentEnabled.value = enabled;
    return runCommand("quote-accent-toggle", enabled ? "1" : "0");
  }

  function pickTableHeaderColor(value: unknown) {
    const color = String(value || "").trim();
    if (!color) return false;
    const ok = color === tableHeaderThemeValue ? runCommand("table-header-theme") : runCommand("table-cell-bg", color);
    if (ok) closePalette();
    return ok;
  }

  return {
    applyFontSize,
    applyHighlightColor,
    applyListStyle,
    applyTextColor,
    handleFontSizeChange,
    handleHeadingChange,
    pickQuoteAccent,
    pickQuoteAccentEnabled,
    pickQuoteBackground,
    pickQuotePreset,
    pickTableHeaderColor,
  };
}

export function usePreviewToolbarOptions(options: PreviewToolbarOptionsOptions = {}) {
  const previewToolbarFontSizeValue = options.previewToolbarFontSizeValue;
  const selectedTemplateThemeColors = options.selectedTemplateThemeColors;
  const getPreviewDoc = options.getPreviewDoc || (() => "");

  const previewHeadingTags = richEditorHeadingTags;
  const previewBlockFormatOptions = richEditorBlockFormatOptions;
  const previewFontSizeOptions = fontSizeSelectOptions(richEditorFontSizeOptions);
  const previewToolbarFontSizeOptions = computed(() =>
    fontSizeSelectOptions(
      mergedRichEditorFontSizeOptions(previewToolbarFontSizeValue?.value, richEditorFontSizeOptions)
    )
  );
  const previewListStyleOptions = richEditorListStyleOptions;
  const previewTextColorPresets = richEditorTextColorPresets;
  const previewHighlightPresets = richEditorHighlightPresets;
  const previewQuoteBgPresets = richEditorQuoteBgPresets;
  const previewTableHeaderPresets = createRichEditorTableHeaderPresets(TABLE_HEADER_THEME_VALUE);
  const previewQuoteThemeDefaults = computed(() =>
    resolvePreviewThemeQuoteDefaults(selectedTemplateThemeColors?.value, getPreviewDoc())
  );
  const previewQuoteBgPresetOptions = computed(() => {
    const themePreset = {
      label: "主题",
      value: previewQuoteThemeDefaults.value.background,
      accent: previewQuoteThemeDefaults.value.accent,
    };
    const merged = [themePreset, ...previewQuoteBgPresets];
    const seen = new Set<string>();
    return merged.filter((item) => {
      const key = `${String(item.value || "").toLowerCase()}|${String(item.accent || "").toLowerCase()}`;
      if (seen.has(key)) return false;
      seen.add(key);
      return true;
    });
  });
  const previewTableThemeGradient = computed(() => {
    const primary = normalizePreviewHexColor(selectedTemplateThemeColors?.value?.primary || "", "#5e5ce6") || "#5e5ce6";
    const secondary = normalizePreviewHexColor(selectedTemplateThemeColors?.value?.secondary || "", primary) || primary;
    return `linear-gradient(135deg, ${primary} 0%, ${secondary} 100%)`;
  });

  return {
    previewBlockFormatOptions,
    previewFontSizeOptions,
    previewHeadingTags,
    previewHighlightPresets,
    previewListStyleOptions,
    previewQuoteBgPresetOptions,
    previewQuoteBgPresets,
    previewQuoteThemeDefaults,
    previewTableHeaderPresets,
    previewTableThemeGradient,
    previewTextColorPresets,
    previewToolbarFontSizeOptions,
  };
}
