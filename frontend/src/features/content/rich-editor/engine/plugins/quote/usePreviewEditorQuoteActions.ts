import { computed, ref } from "vue";

import type { RichEditorNodeAttrs } from "../../../types";

type ColorNormalizer = (value: unknown, fallback?: string) => string;
type StyleColorExtractor = (styleText: unknown, propertyName: string) => unknown;
type QuotePreset = {
  accent?: string | undefined;
  label?: string | undefined;
  value?: string | undefined;
};
type QuoteThemeDefaults = {
  accent: string;
  background: string;
};
type PreviewEditorCommandChain = {
  run: () => unknown;
  toggleBlockquote: () => PreviewEditorCommandChain;
  updateAttributes: (name: string, attributes: RichEditorNodeAttrs) => PreviewEditorCommandChain;
};
type PreviewEditorQuoteActionsOptions = {
  closePalette?: (() => void) | undefined;
  coerceColor?: ((value: unknown, fallback?: string) => string) | undefined;
  darkenColor?: ((value: string) => string) | undefined;
  defaultAccent?: string | undefined;
  defaultBackground?: string | undefined;
  extractStyleColor?: StyleColorExtractor | undefined;
  getBlockquoteAttrs?: (() => RichEditorNodeAttrs | null) | undefined;
  getPreviewDoc?: (() => unknown) | undefined;
  isBlockquoteActive?: (() => unknown) | undefined;
  normalizeColor?: ColorNormalizer | undefined;
  presets?: QuotePreset[] | undefined;
  runWithChain?: ((callback: (chain: PreviewEditorCommandChain) => PreviewEditorCommandChain) => unknown) | undefined;
};

function extractQuoteThemeDefaults(previewDoc: unknown, normalizeColor: ColorNormalizer): QuoteThemeDefaults {
  const html = String(previewDoc || "");
  if (!html.trim()) return { background: "", accent: "" };
  const styleText = Array.from(html.matchAll(/<style[^>]*>([\s\S]*?)<\/style>/gi))
    .map((match) => match[1] || "")
    .join("\n");
  if (!styleText.trim()) return { background: "", accent: "" };
  const blockquoteRule = styleText.match(/blockquote\s*\{([\s\S]*?)\}/i)?.[1] || "";
  if (!blockquoteRule.trim()) return { background: "", accent: "" };
  const background = normalizeColor(
    blockquoteRule.match(/background(?:-color)?\s*:\s*([^;]+)/i)?.[1]?.match(/#[\da-f]{6}/i)?.[0] || ""
  );
  const accent = normalizeColor(
    blockquoteRule.match(/border-left(?:-color)?\s*:\s*([^;]+)/i)?.[1]?.match(/#[\da-f]{6}/i)?.[0] || ""
  );
  return { background, accent };
}

export function usePreviewEditorQuoteActions(options: PreviewEditorQuoteActionsOptions = {}) {
  const {
    defaultBackground = "#f5f5ff",
    defaultAccent = "#5e5ce6",
    presets = [],
    getPreviewDoc: getPreviewDocOption,
    getBlockquoteAttrs: getBlockquoteAttrsOption,
    isBlockquoteActive: isBlockquoteActiveOption,
    runWithChain: runWithChainOption,
    closePalette: closePaletteOption,
    normalizeColor: normalizeColorOption,
    coerceColor: coerceColorOption,
    extractStyleColor: extractStyleColorOption,
    darkenColor: darkenColorOption,
  } = options;
  const getPreviewDoc = getPreviewDocOption as () => unknown;
  const getBlockquoteAttrs = getBlockquoteAttrsOption as () => RichEditorNodeAttrs | null | undefined;
  const isBlockquoteActive = isBlockquoteActiveOption as () => unknown;
  const runWithChain = runWithChainOption as (
    callback: (chain: PreviewEditorCommandChain) => PreviewEditorCommandChain
  ) => unknown;
  const closePalette = closePaletteOption as () => void;
  const normalizeColor = normalizeColorOption as ColorNormalizer;
  const coerceColor = coerceColorOption as (value: unknown, fallback?: string) => string;
  const extractStyleColor = extractStyleColorOption as StyleColorExtractor;
  const darkenColor = darkenColorOption as (value: string) => string;

  const customQuoteBgColor = ref(defaultBackground);
  let lastAppliedQuoteTheme: QuoteThemeDefaults = {
    background: defaultBackground,
    accent: defaultAccent,
  };

  const quoteThemeDefaults = computed(() => {
    const defaults = extractQuoteThemeDefaults(getPreviewDoc(), normalizeColor);
    return {
      background: defaults.background || defaultBackground,
      accent: defaults.accent || defaultAccent,
    };
  });
  const quoteBgPresetOptions = computed(() => {
    const themePreset = {
      label: "主题",
      value: quoteThemeDefaults.value.background,
      accent: quoteThemeDefaults.value.accent,
    };
    const merged = [themePreset, ...presets];
    const seen = new Set<string>();
    return merged.filter((item) => {
      const key = `${String(item.value || "").toLowerCase()}|${String(item.accent || "").toLowerCase()}`;
      if (seen.has(key)) return false;
      seen.add(key);
      return true;
    });
  });

  function syncQuoteThemeDraft(force = false): void {
    const defaults = quoteThemeDefaults.value;
    const currentBackground = normalizeColor(customQuoteBgColor.value, defaultBackground);
    const currentMatchesLastApplied = currentBackground === lastAppliedQuoteTheme.background;
    const currentIsBaseFallback = currentBackground === defaultBackground;
    if (force || currentMatchesLastApplied || currentIsBaseFallback) {
      customQuoteBgColor.value = defaults.background;
    }
    lastAppliedQuoteTheme = { ...defaults };
  }

  function resolveQuoteAccentColor(backgroundColor: unknown): string {
    const normalized = normalizeColor(backgroundColor);
    if (!normalized) return quoteThemeDefaults.value.accent;
    if (normalized === quoteThemeDefaults.value.background) return quoteThemeDefaults.value.accent;
    return quoteBgPresetOptions.value.find((item) => item.value === normalized)?.accent || darkenColor(normalized);
  }

  function syncQuotePaletteColor(): void {
    const attrs = getBlockquoteAttrs() || {};
    const currentColor =
      normalizeColor(attrs["quoteBg"]) ||
      coerceColor(attrs["data-quote-bg"]) ||
      coerceColor(extractStyleColor(attrs["style"], "background(?:-color)?")) ||
      quoteThemeDefaults.value.background;
    customQuoteBgColor.value = currentColor;
  }

  function toggleQuoteBlock(): void {
    if (isBlockquoteActive()) {
      runWithChain((chain) => chain.toggleBlockquote());
      return;
    }
    const defaults = quoteThemeDefaults.value;
    customQuoteBgColor.value = defaults.background;
    runWithChain((chain) =>
      chain.toggleBlockquote().updateAttributes("blockquote", {
        quoteBg: defaults.background,
        quoteAccent: defaults.accent,
      })
    );
  }

  function applyQuoteBackground(value: unknown): void {
    const background = normalizeColor(value);
    if (!background) return;
    customQuoteBgColor.value = background;
    const accent = resolveQuoteAccentColor(background);
    runWithChain((chain) => {
      let nextChain = chain;
      if (!isBlockquoteActive()) {
        nextChain = nextChain.toggleBlockquote();
      }
      return nextChain.updateAttributes("blockquote", {
        quoteBg: background,
        quoteAccent: accent,
      });
    });
    closePalette();
  }

  return {
    customQuoteBgColor,
    quoteBgPresetOptions,
    quoteThemeDefaults,
    applyQuoteBackground,
    resolveQuoteAccentColor,
    syncQuotePaletteColor,
    syncQuoteThemeDraft,
    toggleQuoteBlock,
  };
}
