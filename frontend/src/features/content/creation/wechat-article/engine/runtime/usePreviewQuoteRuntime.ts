import { watch, type WatchSource } from "vue";

import { BASE_PREVIEW_QUOTE_ACCENT, BASE_PREVIEW_QUOTE_BG } from "../../config";
import { isDomElement } from "../../lib/dom";
import { replaceHtmlSourceBlocksAtIndex } from "../../lib/htmlSourceEditing";
import { previewNodeText } from "../../lib/previewAiContext";
import { serializePreviewEditedNode } from "../../lib/previewEditedNode";
import { previewQuoteAccentVisible } from "../../lib/previewQuoteDom";
import { normalizePreviewHexColor } from "../../lib/previewTheme";
import { normalizePreviewPlainTextHtml } from "../../lib/previewTextEditing";

type RefLike<T = unknown> = {
  value: T;
};

type PreviewQuoteStream = {
  contentFormat?: unknown | undefined;
  markdown: string;
};

type PreviewQuoteInlineState = {
  originalHtml?: unknown | undefined;
  originalOuterHtml?: unknown | undefined;
};

type PreviewQuoteThemeDefaults = {
  accent?: unknown | undefined;
  background?: unknown | undefined;
};

type PreviewQuotePresetOption = {
  accent?: unknown | undefined;
  value: string;
};

type PreviewQuoteStyleOptions = {
  accent?: unknown | undefined;
  accentEnabled?: unknown | undefined;
  background?: unknown | undefined;
};

type PreviewQuotePersistOptions = {
  skipHistory?: unknown | undefined;
};

interface PreviewInlineEditOptions {
  [key: string]: unknown;
  placeCaret?: boolean | undefined;
}

interface PreviewRefreshOptions {
  [key: string]: unknown;
  delayMs?: number | undefined;
  force?: boolean | undefined;
}

export type PreviewQuoteFormattingOptions = {
  clearInlinePreviewEditing?: ((options?: unknown) => unknown) | undefined;
  clearTransientRedoHtml?: (() => unknown) | undefined;
  customQuoteAccentColor?: RefLike<unknown> | undefined;
  customQuoteBgColor?: RefLike<unknown> | undefined;
  focusPreviewEditableNode?: ((node: unknown, options?: PreviewInlineEditOptions) => unknown) | undefined;
  getInlineEditNode?: (() => unknown) | undefined;
  getPreviewNodeBlockCount?: ((node: unknown) => unknown) | undefined;
  getQuoteBgPresetOptions?: (() => PreviewQuotePresetOption[]) | undefined;
  getQuoteThemeDefaults?: (() => PreviewQuoteThemeDefaults) | undefined;
  inlineState?: PreviewQuoteInlineState | undefined;
  previewSourceBlockHtml?: ((tagName: string, innerHtml: unknown) => string) | undefined;
  quoteAccentEnabled?: RefLike<unknown> | undefined;
  rememberPreviewHistoryBaseline?: (() => unknown) | undefined;
  rememberPreviewInlineSelection?: ((node: unknown) => unknown) | undefined;
  replacePreviewEditingNode?: ((tagName: string, options?: PreviewInlineEditOptions) => unknown) | undefined;
  schedulePreviewInlineAutoSave?: ((delayMs?: unknown) => unknown) | undefined;
  schedulePreviewRefreshAfterInlineCommit?: ((options?: PreviewRefreshOptions) => unknown) | undefined;
  stream?: PreviewQuoteStream | undefined;
};

export type PreviewQuoteThemeDraftSyncOptions = {
  autoSync?: boolean | undefined;
  customQuoteAccentColor?: RefLike<unknown> | undefined;
  customQuoteBgColor?: RefLike<unknown> | undefined;
  getQuoteThemeDefaults?: (() => PreviewQuoteThemeDefaults) | undefined;
  previewDocSource?: WatchSource<unknown> | null | undefined;
  quoteDefaultsSource?: WatchSource<unknown> | null | undefined;
  templateIdentitySource?: WatchSource<unknown> | null | undefined;
};

function asHtmlElement(node: unknown): HTMLElement | null {
  return isDomElement(node) ? (node as HTMLElement) : null;
}

export function usePreviewQuoteFormattingActions(options: PreviewQuoteFormattingOptions = {}) {
  const stream = options.stream as PreviewQuoteStream;
  const inlineState = options.inlineState || {};
  const customQuoteBgColor = options.customQuoteBgColor;
  const customQuoteAccentColor = options.customQuoteAccentColor;
  const quoteAccentEnabled = options.quoteAccentEnabled;

  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getQuoteThemeDefaults: () => PreviewQuoteThemeDefaults = options.getQuoteThemeDefaults || (() => ({}));
  const getQuoteBgPresetOptions: () => PreviewQuotePresetOption[] = options.getQuoteBgPresetOptions || (() => []);
  const getPreviewNodeBlockCount = options.getPreviewNodeBlockCount || (() => 1);
  const replacePreviewEditingNode = options.replacePreviewEditingNode || (() => false);
  const previewSourceBlockHtml = options.previewSourceBlockHtml || (() => "");
  const rememberPreviewInlineSelection = options.rememberPreviewInlineSelection || (() => false);
  const focusPreviewEditableNode = options.focusPreviewEditableNode || (() => false);
  const clearInlinePreviewEditing = options.clearInlinePreviewEditing || (() => {});
  const rememberPreviewHistoryBaseline = options.rememberPreviewHistoryBaseline || (() => {});
  const schedulePreviewInlineAutoSave = options.schedulePreviewInlineAutoSave || (() => {});
  const schedulePreviewRefreshAfterInlineCommit = options.schedulePreviewRefreshAfterInlineCommit || (() => {});
  const clearTransientRedoHtml = options.clearTransientRedoHtml || (() => {});

  function quoteAccentForBackground(background: unknown) {
    const defaults = getQuoteThemeDefaults();
    const normalized = normalizePreviewHexColor(background);
    if (!normalized) return defaults.accent;
    if (normalized === defaults.background) {
      return defaults.accent;
    }
    return (
      getQuoteBgPresetOptions().find((item) => item.value.toLowerCase() === normalized)?.accent ||
      customQuoteAccentColor?.value ||
      defaults.accent
    );
  }

  function resolveQuotePreset(background: unknown) {
    const normalized = String(background || "")
      .trim()
      .toLowerCase();
    return getQuoteBgPresetOptions().find((item) => item.value.toLowerCase() === normalized) || null;
  }

  function ensureQuoteNode() {
    let node = asHtmlElement(getInlineEditNode());
    if (!node) return null;
    if (String(node.tagName || "").toLowerCase() !== "blockquote") {
      replacePreviewEditingNode("blockquote", { placeCaret: false });
      node = asHtmlElement(getInlineEditNode());
    }
    return node;
  }

  function applyQuoteStyle(styleOptions: PreviewQuoteStyleOptions = {}) {
    const node = ensureQuoteNode();
    if (!node) return false;
    const defaults = getQuoteThemeDefaults();
    const background = String(
      styleOptions.background || node.getAttribute("data-quote-bg") || customQuoteBgColor?.value || defaults.background
    ).trim();
    const accent = String(
      styleOptions.accent || node.getAttribute("data-quote-accent") || quoteAccentForBackground(background)
    ).trim();
    const accentEnabled =
      styleOptions?.accentEnabled === undefined ? previewQuoteAccentVisible(node) : Boolean(styleOptions.accentEnabled);
    if (!background || !accent) return false;
    if (customQuoteBgColor) customQuoteBgColor.value = background;
    if (customQuoteAccentColor) customQuoteAccentColor.value = accent;
    if (quoteAccentEnabled) quoteAccentEnabled.value = accentEnabled;
    node.style.backgroundColor = background;
    if (accentEnabled) {
      node.style.borderLeft = `4px solid ${accent}`;
      node.style.borderLeftColor = accent;
    } else {
      node.style.borderLeft = "0";
      node.style.borderLeftStyle = "none";
      node.style.borderLeftWidth = "0";
      node.style.borderLeftColor = "transparent";
    }
    node.style.borderRadius = "12px";
    node.style.padding = "14px 16px";
    node.style.margin = "18px 0";
    node.setAttribute("data-quote-bg", background);
    node.setAttribute("data-quote-accent", accent);
    node.setAttribute("data-quote-line", accentEnabled ? "1" : "0");
    rememberPreviewInlineSelection(node);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  function persistInlineNodeToSource(node: unknown, persistOptions: PreviewQuotePersistOptions = {}) {
    if (!isDomElement(node) || stream.contentFormat !== "html") return false;
    const sourceIndex = Number(node.getAttribute("data-preview-source-index"));
    if (!Number.isFinite(sourceIndex)) return false;
    const replacementHtml = serializePreviewEditedNode(node);
    if (!replacementHtml.trim()) return false;
    const nextHtml = replaceHtmlSourceBlocksAtIndex(
      stream.markdown,
      sourceIndex,
      getPreviewNodeBlockCount(node),
      replacementHtml
    );
    if (!nextHtml.trim()) return false;
    const changed = nextHtml !== stream.markdown;
    if (changed) {
      if (!persistOptions.skipHistory) {
        rememberPreviewHistoryBaseline();
      }
      stream.markdown = nextHtml;
      schedulePreviewInlineAutoSave();
    }
    if (getInlineEditNode() === node) {
      inlineState.originalHtml = node.innerHTML;
      inlineState.originalOuterHtml = replacementHtml;
      clearTransientRedoHtml();
    }
    return changed;
  }

  function applyQuoteBackground(value: unknown) {
    const background = String(value || "").trim();
    if (!background) return false;
    const preset = resolveQuotePreset(background);
    return applyQuoteStyle({
      background,
      accent: preset?.accent || customQuoteAccentColor?.value || quoteAccentForBackground(background),
      accentEnabled: quoteAccentEnabled?.value,
    });
  }

  function applyQuoteAccent(value: unknown) {
    const accent = String(value || "").trim();
    if (!accent) return false;
    return applyQuoteStyle({ accent });
  }

  function applyQuoteAccentEnabled(value: unknown) {
    const enabled =
      value === true ||
      value === "1" ||
      value === 1 ||
      String(value || "")
        .trim()
        .toLowerCase() === "true";
    return applyQuoteStyle({ accentEnabled: enabled });
  }

  function quoteParagraphHtmlParts(node: unknown) {
    if (!isDomElement(node)) return [];
    const children = Array.from(node.children || []).filter((child) =>
      ["p", "div", "section"].includes(String(child.tagName || "").toLowerCase())
    );
    const parts = children.length
      ? children.map((child) => child.innerHTML.trim())
      : [String(node.innerHTML || "").trim()];
    const textFallback = normalizePreviewPlainTextHtml(previewNodeText(node));
    return (parts.filter((part) => String(part || "").trim()) || []).length
      ? parts.filter((part) => String(part || "").trim())
      : [textFallback];
  }

  function cancelQuoteBlock() {
    const node = getInlineEditNode();
    if (!isDomElement(node) || String(node.tagName || "").toLowerCase() !== "blockquote") return false;
    const sourceIndex = Number(node.getAttribute("data-preview-source-index"));
    const replacementHtml = quoteParagraphHtmlParts(node)
      .map((part) => previewSourceBlockHtml("p", part))
      .join("");
    if (!replacementHtml.trim()) return false;
    const template = node.ownerDocument.createElement("template");
    template.innerHTML = replacementHtml;
    const replacements = Array.from(template.content.childNodes).filter((child) => isDomElement(child));
    if (!replacements.length) return false;
    if (Number.isFinite(sourceIndex) && stream.contentFormat === "html") {
      const nextHtml = replaceHtmlSourceBlocksAtIndex(
        stream.markdown,
        sourceIndex,
        getPreviewNodeBlockCount(node),
        replacementHtml
      );
      node.replaceWith(...replacements);
      clearInlinePreviewEditing();
      if (!nextHtml.trim() || nextHtml === stream.markdown) {
        schedulePreviewRefreshAfterInlineCommit({ force: true, delayMs: 0 });
        return true;
      }
      rememberPreviewHistoryBaseline();
      stream.markdown = nextHtml;
      if (quoteAccentEnabled) quoteAccentEnabled.value = false;
      schedulePreviewInlineAutoSave();
      schedulePreviewRefreshAfterInlineCommit({ force: true, delayMs: 0 });
      return true;
    }
    node.replaceWith(...replacements);
    clearInlinePreviewEditing();
    if (quoteAccentEnabled) quoteAccentEnabled.value = false;
    return true;
  }

  function toggleQuoteBlock() {
    const node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const currentTag = String(node.tagName || "").toLowerCase();
    if (currentTag === "blockquote") {
      return cancelQuoteBlock();
    }
    const replaced = replacePreviewEditingNode("blockquote", { placeCaret: false });
    if (!replaced) return false;
    const defaults = getQuoteThemeDefaults();
    const styled = applyQuoteStyle({
      background: customQuoteBgColor?.value || defaults.background,
      accent:
        customQuoteAccentColor?.value || quoteAccentForBackground(customQuoteBgColor?.value || defaults.background),
      accentEnabled: quoteAccentEnabled?.value,
    });
    const nextNode = getInlineEditNode();
    if (styled && isDomElement(nextNode)) {
      persistInlineNodeToSource(nextNode);
    }
    return styled;
  }

  return {
    applyQuoteAccent,
    applyQuoteAccentEnabled,
    applyQuoteBackground,
    applyQuoteStyle,
    cancelQuoteBlock,
    persistInlineNodeToSource,
    quoteAccentForBackground,
    quoteParagraphHtmlParts,
    resolveQuotePreset,
    toggleQuoteBlock,
  };
}

export function usePreviewQuoteThemeDraftSync(options: PreviewQuoteThemeDraftSyncOptions = {}) {
  const customQuoteBgColor = options.customQuoteBgColor;
  const customQuoteAccentColor = options.customQuoteAccentColor;
  const getQuoteThemeDefaults: () => PreviewQuoteThemeDefaults = options.getQuoteThemeDefaults || (() => ({}));
  const templateIdentitySource = options.templateIdentitySource || null;
  const previewDocSource = options.previewDocSource || null;
  const quoteDefaultsSource =
    options.quoteDefaultsSource ||
    (() => {
      const defaults = getQuoteThemeDefaults();
      return `${defaults.background}|${defaults.accent}`;
    });

  let lastAppliedTheme: PreviewQuoteThemeDefaults = {
    background: BASE_PREVIEW_QUOTE_BG,
    accent: BASE_PREVIEW_QUOTE_ACCENT,
  };

  function sync(force = false) {
    const defaults = getQuoteThemeDefaults();
    const currentBackground = normalizePreviewHexColor(customQuoteBgColor?.value, BASE_PREVIEW_QUOTE_BG);
    const currentAccent = normalizePreviewHexColor(customQuoteAccentColor?.value, BASE_PREVIEW_QUOTE_ACCENT);
    const currentMatchesLastApplied =
      currentBackground === lastAppliedTheme.background && currentAccent === lastAppliedTheme.accent;
    const currentIsBaseFallback =
      currentBackground === BASE_PREVIEW_QUOTE_BG && currentAccent === BASE_PREVIEW_QUOTE_ACCENT;
    if (force || currentMatchesLastApplied || currentIsBaseFallback) {
      if (customQuoteBgColor) customQuoteBgColor.value = defaults.background;
      if (customQuoteAccentColor) customQuoteAccentColor.value = defaults.accent;
    }
    lastAppliedTheme = { ...defaults };
  }

  if (options.autoSync !== false) {
    if (templateIdentitySource) {
      watch(templateIdentitySource, () => sync(true), { immediate: true });
    }
    if (quoteDefaultsSource) {
      watch(quoteDefaultsSource, () => sync(false));
    }
    if (previewDocSource) {
      watch(previewDocSource, () => sync(false));
    }
  }

  return {
    sync,
  };
}
