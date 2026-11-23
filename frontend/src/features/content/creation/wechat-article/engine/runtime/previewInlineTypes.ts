export type RefLike<T = unknown> = {
  value: T;
};

export type StreamDraftState = {
  active?: boolean | undefined;
  articleId?: unknown | undefined;
  articleTitle?: string | undefined;
  contentFormat?: string | undefined;
  markdown?: string | undefined;
  persistedTitle?: string | undefined;
};

export type ToolbarInteractionState = {
  clearSavedRange?: (() => void) | undefined;
  getInteractionUntil?: (() => number) | undefined;
  getSavedRange?: (() => Range | null) | undefined;
  isSelectActive?: (() => boolean) | undefined;
  reset?: (() => void) | undefined;
  setSavedRange?: ((range: Range) => void) | undefined;
};

export type PreviewInlineState = {
  outlineSource?: RefLike<(() => string) | null>;
  activeCell?: Element | null | undefined;
  cleanup?: ((() => void) | null) | undefined;
  node?: Element | null | undefined;
  originalHtml?: string | undefined;
  originalOuterHtml?: string | undefined;
};

export type NotifyLike = {
  info?: ((message: string) => void) | undefined;
};

export type PreviewFocusOptions = {
  placeCaret?: boolean | undefined;
};

export type PreviewCaretOptions = PreviewFocusOptions & {
  caretTarget?: unknown | undefined;
  clientX?: unknown | undefined;
  clientY?: unknown | undefined;
};

export type PreviewRefreshOptions = {
  delayMs?: unknown | undefined;
  force?: boolean | undefined;
};

export type QuoteThemeDefaults = {
  accent?: string | undefined;
  background?: string | undefined;
};
