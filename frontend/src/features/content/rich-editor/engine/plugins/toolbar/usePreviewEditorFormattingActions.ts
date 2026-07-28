import { computed, nextTick, type Ref } from "vue";

import type { RichEditorNodeAttrs } from "../../../types";

type PreviewEditorSelectionRange = {
  from: number;
  to: number;
};
type PreviewEditorRunOptions = {
  restoreSelection?: boolean | undefined;
};
type PreviewEditorLinkRequest = {
  initialHref: string;
  submit: (href: unknown) => boolean;
};
type PreviewEditorCommandResult = {
  run: () => unknown;
};
type PreviewEditorFocusPosition = "all" | "end" | "start" | boolean | number | null;
type PreviewEditorCommandChain = PreviewEditorCommandResult & {
  clearNodes: () => PreviewEditorCommandChain;
  extendMarkRange: (name: string) => PreviewEditorCommandChain;
  focus: (position?: PreviewEditorFocusPosition, options?: { scrollIntoView?: boolean }) => PreviewEditorCommandChain;
  setColor: (color: string) => PreviewEditorCommandChain;
  setHeading: (options: { level: 1 | 2 | 3 | 4 | 5 | 6 }) => PreviewEditorCommandChain;
  setHighlight: (options: { color: string }) => PreviewEditorCommandChain;
  setImage: (options: { alt: string; src: string }) => PreviewEditorCommandChain;
  setLink: (options: { href: string }) => PreviewEditorCommandChain;
  setParagraph: () => PreviewEditorCommandChain;
  setTextSelection: (range: PreviewEditorSelectionRange | number) => PreviewEditorCommandChain;
  unsetAllMarks: () => PreviewEditorCommandChain;
  unsetBackgroundColor: () => PreviewEditorCommandChain;
  unsetFontSize: () => PreviewEditorCommandChain;
  unsetLineHeight: () => PreviewEditorCommandChain;
  unsetLink: () => PreviewEditorCommandChain;
};
type PreviewEditorLike = {
  chain: () => PreviewEditorCommandChain;
  getAttributes: (name: string) => RichEditorNodeAttrs;
  isActive: (name: string, attributes?: RichEditorNodeAttrs) => unknown;
};
type PreviewEditorFormattingOptions = {
  clampSelectionRange?:
    | ((range?: PreviewEditorSelectionRange | null) => PreviewEditorSelectionRange | null)
    | undefined;
  closePalette?: (() => void) | undefined;
  customHighlightColor?: Ref<string> | undefined;
  customTextColor?: Ref<string> | undefined;
  editor?: Ref<PreviewEditorLike | null | undefined>;
  getEditor?: (() => PreviewEditorLike | null) | undefined;
  getScrollTop?: (() => number) | undefined;
  getStateSelectionRange?: (currentEditor?: PreviewEditorLike | null | undefined) => PreviewEditorSelectionRange | null;
  isReadOnly?: (() => unknown) | undefined;
  normalizeHexColor?: ((value: unknown, fallback?: string) => string) | undefined;
  restoreScrollTop?: ((scrollTop: number) => void) | undefined;
  requestLinkHref?: ((request: PreviewEditorLinkRequest) => unknown) | undefined;
  run?: (
    command: (chain: PreviewEditorCommandChain) => PreviewEditorCommandResult,
    options?: PreviewEditorRunOptions
  ) => unknown;
  selectionVersion?: Ref<unknown> | undefined;
  setSavedSelection?: (range: PreviewEditorSelectionRange | null | undefined) => void;
  toggleQuoteBlock?: (() => unknown) | undefined;
};

export function usePreviewEditorFormattingActions(options: PreviewEditorFormattingOptions = {}) {
  const getEditor = options.getEditor || (() => options.editor?.value || null);
  const customHighlightColor = options.customHighlightColor;
  const customTextColor = options.customTextColor;
  const selectionVersion = options.selectionVersion;
  const isReadOnly = options.isReadOnly || (() => false);
  const run = options.run || (() => false);
  const toggleQuoteBlock = options.toggleQuoteBlock || (() => false);
  const normalizeHexColor = options.normalizeHexColor || ((value) => String(value || "").trim());
  const clampSelectionRange = options.clampSelectionRange || (() => null);
  const getStateSelectionRange = options.getStateSelectionRange || (() => null);
  const getScrollTop = options.getScrollTop || (() => 0);
  const restoreScrollTop = options.restoreScrollTop || (() => {});
  const requestLinkHref = options.requestLinkHref || (() => false);
  const setSavedSelection = options.setSavedSelection || (() => {});
  const closePalette = options.closePalette || (() => {});

  const currentBlockValue = computed(() => {
    void selectionVersion?.value;
    const currentEditor = getEditor();
    if (!currentEditor) return "paragraph";
    if (currentEditor.isActive("heading", { level: 1 })) return "h1";
    if (currentEditor.isActive("heading", { level: 2 })) return "h2";
    if (currentEditor.isActive("heading", { level: 3 })) return "h3";
    if (currentEditor.isActive("heading", { level: 4 })) return "h4";
    return "paragraph";
  });

  function setBlock(value: unknown): void {
    if (isReadOnly() || !getEditor()) return;
    if (value === "paragraph") {
      run((chain) => chain.unsetFontSize().unsetLineHeight().setParagraph());
      return;
    }
    if (value === "blockquote") {
      toggleQuoteBlock();
      return;
    }
    const level = Number(String(value).replace("h", ""));
    if (level === 1 || level === 2 || level === 3 || level === 4 || level === 5 || level === 6) {
      run((chain) => chain.unsetFontSize().unsetLineHeight().setHeading({ level }));
    }
  }

  function normalizeUrl(value: unknown): string {
    const url = String(value || "").trim();
    if (!url) return "";
    if (/^(https?:|mailto:|tel:|#)/i.test(url)) return url;
    return `https://${url}`;
  }

  function applyLinkHref(
    hrefInput: unknown,
    range: PreviewEditorSelectionRange | null = clampSelectionRange(),
    scrollTop = getScrollTop()
  ): boolean {
    const currentEditor = getEditor();
    if (isReadOnly() || !currentEditor) return false;
    const href = normalizeUrl(hrefInput);
    if (!href) return false;
    let chain = currentEditor.chain().focus(null, { scrollIntoView: false });
    if (range) chain = chain.setTextSelection(range);
    chain.extendMarkRange("link").setLink({ href }).run();
    if (range) setSavedSelection(range);
    nextTick(() => restoreScrollTop(scrollTop));
    return true;
  }

  function setLink(): void {
    const currentEditor = getEditor();
    if (isReadOnly() || !currentEditor) return;
    const scrollTop = getScrollTop();
    const range = clampSelectionRange();
    const previousUrl = String(currentEditor.getAttributes("link")["href"] || "");
    requestLinkHref({
      initialHref: previousUrl || "https://",
      submit: (href) => applyLinkHref(href, range, scrollTop),
    });
  }

  function clearLink(): void {
    run((chain) => chain.extendMarkRange("link").unsetLink());
  }

  function insertImageByUrl(src: string, alt = "配图"): void {
    const currentEditor = getEditor();
    if (isReadOnly() || !currentEditor || !src) return;
    run((chain) => chain.setImage({ src, alt }), { restoreSelection: true });
  }

  function applyTextColor(value: unknown): void {
    const normalized = normalizeHexColor(value);
    if (!normalized) return;
    if (customTextColor) customTextColor.value = normalized;
    run((chain) => chain.setColor(normalized));
    closePalette();
  }

  function applyHighlightColor(value: unknown): void {
    const normalized = normalizeHexColor(value);
    if (!normalized) return;
    if (customHighlightColor) customHighlightColor.value = normalized;
    run((chain) => chain.setHighlight({ color: normalized }));
    closePalette();
  }

  function clearFormatting(): void {
    run((chain) => chain.unsetAllMarks().unsetFontSize().unsetLineHeight().unsetBackgroundColor().clearNodes());
  }

  return {
    applyHighlightColor,
    applyLinkHref,
    applyTextColor,
    clearFormatting,
    clearLink,
    currentBlockValue,
    getStateSelectionRange,
    insertImageByUrl,
    normalizeUrl,
    setBlock,
    setLink,
  };
}
