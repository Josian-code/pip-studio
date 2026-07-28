import { nextTick, ref } from "vue";

import type { RichEditorCommandOptions, RichEditorNodeAttrs } from "../../../types";

type PreviewEditorSelectionRange = {
  from: number;
  to: number;
};
type PreviewEditorTextBlockRange = PreviewEditorSelectionRange & {
  explicitSelection: boolean;
  text: string;
};
type PreviewEditorSelectionPoint = {
  end: () => number;
  parent?: {
    isTextblock?: boolean | undefined;
  };
  start: () => number;
};
type PreviewEditorSelectionState = PreviewEditorSelectionRange & {
  $from: PreviewEditorSelectionPoint;
};
type PreviewEditorDoc = {
  content: {
    size: number;
  };
  textBetween: (from: number, to: number, blockSeparator?: string) => string;
};
type PreviewEditorState = {
  doc: PreviewEditorDoc;
  selection: PreviewEditorSelectionState;
};
type PreviewEditorView = {
  dom?: Node | null | undefined;
  posAtDOM: (node: Node, offset: number) => number;
};
type PreviewEditorCommandResult = {
  run: () => unknown;
};
type PreviewEditorFocusPosition = "all" | "end" | "start" | boolean | number | null;
type PreviewEditorCommandChain = PreviewEditorCommandResult & {
  clearNodes: () => PreviewEditorCommandChain;
  deleteSelection: () => PreviewEditorCommandChain;
  extendMarkRange: (name: string) => PreviewEditorCommandChain;
  focus: (position?: PreviewEditorFocusPosition, options?: { scrollIntoView?: boolean }) => PreviewEditorCommandChain;
  insertContent: (content: string) => PreviewEditorCommandChain;
  redo: () => PreviewEditorCommandChain;
  setColor: (color: string) => PreviewEditorCommandChain;
  setHeading: (options: { level: 1 | 2 | 3 | 4 | 5 | 6 }) => PreviewEditorCommandChain;
  setHighlight: (options: { color: string }) => PreviewEditorCommandChain;
  setHorizontalRule: () => PreviewEditorCommandChain;
  setImage: (options: { alt: string; src: string }) => PreviewEditorCommandChain;
  setLink: (options: { href: string }) => PreviewEditorCommandChain;
  setParagraph: () => PreviewEditorCommandChain;
  setTextAlign: (alignment: string) => PreviewEditorCommandChain;
  setTextSelection: (range: PreviewEditorSelectionRange | number) => PreviewEditorCommandChain;
  toggleBlockquote: () => PreviewEditorCommandChain;
  toggleBold: () => PreviewEditorCommandChain;
  toggleBulletList: () => PreviewEditorCommandChain;
  toggleCode: () => PreviewEditorCommandChain;
  toggleItalic: () => PreviewEditorCommandChain;
  toggleOrderedList: () => PreviewEditorCommandChain;
  toggleStrike: () => PreviewEditorCommandChain;
  toggleUnderline: () => PreviewEditorCommandChain;
  unsetAllMarks: () => PreviewEditorCommandChain;
  unsetBackgroundColor: () => PreviewEditorCommandChain;
  unsetFontSize: () => PreviewEditorCommandChain;
  unsetLineHeight: () => PreviewEditorCommandChain;
  unsetLink: () => PreviewEditorCommandChain;
  undo: () => PreviewEditorCommandChain;
  updateAttributes: (name: string, attributes: RichEditorNodeAttrs) => PreviewEditorCommandChain;
};
type PreviewEditorLike = {
  chain: () => PreviewEditorCommandChain;
  commands: {
    setTextSelection: (range: PreviewEditorSelectionRange) => unknown;
  };
  isActive?: ((name: string, attributes?: RichEditorNodeAttrs) => unknown) | undefined;
  state: PreviewEditorState;
  view?: PreviewEditorView | null | undefined;
};
type PreviewEditorSelectionRuntimeOptions = {
  getEditor?: (() => PreviewEditorLike | null) | undefined;
  getScrollTop?: (() => number) | undefined;
  isReadOnly?: (() => unknown) | undefined;
  restoreScrollTop?: ((scrollTop: number) => void) | undefined;
};
type PreviewEditorRunOptions = {
  restoreSelection?: boolean | undefined;
};

export function usePreviewEditorSelectionRuntime(options: PreviewEditorSelectionRuntimeOptions = {}) {
  const getEditor = options.getEditor || (() => null);
  const isReadOnly = options.isReadOnly || (() => false);
  const getScrollTop = options.getScrollTop || (() => 0);
  const restoreScrollTop = options.restoreScrollTop || (() => {});

  const selectionVersion = ref(0);
  let savedSelection: PreviewEditorSelectionRange | null = null;

  function bumpSelectionVersion(): void {
    selectionVersion.value += 1;
  }

  function rememberSelection(currentEditor = getEditor()): PreviewEditorSelectionRange | null {
    const view = currentEditor?.view;
    const domSelection = typeof window !== "undefined" ? window.getSelection?.() : null;
    if (view?.dom && domSelection?.rangeCount) {
      const anchorNode = domSelection.anchorNode;
      const focusNode = domSelection.focusNode;
      if (anchorNode && focusNode && view.dom.contains(anchorNode) && view.dom.contains(focusNode)) {
        try {
          const anchorPos = view.posAtDOM(anchorNode, domSelection.anchorOffset);
          const focusPos = view.posAtDOM(focusNode, domSelection.focusOffset);
          savedSelection = {
            from: Math.min(anchorPos, focusPos),
            to: Math.max(anchorPos, focusPos),
          };
          return savedSelection;
        } catch {
          // Fall back to editor state selection if DOM mapping fails.
        }
      }
    }

    const selection = currentEditor?.state?.selection;
    const docSize = currentEditor?.state?.doc?.content?.size;
    if (!selection || !Number.isFinite(docSize)) return savedSelection;
    savedSelection = {
      from: Math.max(0, Math.min(Number(docSize), selection.from)),
      to: Math.max(0, Math.min(Number(docSize), selection.to)),
    };
    return savedSelection;
  }

  function clampSelectionRange(
    range: PreviewEditorSelectionRange | null = savedSelection
  ): PreviewEditorSelectionRange | null {
    const currentEditor = getEditor();
    const docSize = currentEditor?.state?.doc?.content?.size;
    if (!range || !Number.isFinite(docSize)) return null;
    const from = Math.max(0, Math.min(Number(docSize), Number(range.from)));
    const to = Math.max(0, Math.min(Number(docSize), Number(range.to)));
    return { from: Math.min(from, to), to: Math.max(from, to) };
  }

  function getStateSelectionRange(currentEditor = getEditor()): PreviewEditorSelectionRange | null {
    const selection = currentEditor?.state?.selection;
    const docSize = currentEditor?.state?.doc?.content?.size;
    if (!selection || !Number.isFinite(docSize)) return null;
    const safeDocSize = Number(docSize);
    return {
      from: Math.max(0, Math.min(safeDocSize, Number(selection.from))),
      to: Math.max(0, Math.min(safeDocSize, Number(selection.to))),
    };
  }

  function setSavedSelection(range: PreviewEditorSelectionRange | null | undefined): void {
    savedSelection = range || null;
  }

  function restoreSelectionRange(range: PreviewEditorSelectionRange | null | undefined): boolean {
    const currentEditor = getEditor();
    const safeRange = clampSelectionRange(range);
    if (!currentEditor || !safeRange) return false;
    try {
      currentEditor.commands.setTextSelection(safeRange);
      savedSelection = safeRange;
      bumpSelectionVersion();
      return true;
    } catch {
      return false;
    }
  }

  function getCurrentSelectedText(): string {
    const currentEditor = getEditor();
    const range = clampSelectionRange();
    if (!currentEditor || !range || range.from === range.to) return "";
    return currentEditor.state.doc.textBetween(range.from, range.to, "\n").trim();
  }

  function getCurrentTextBlockRange(): PreviewEditorTextBlockRange | null {
    const currentEditor = getEditor();
    const state = currentEditor?.state;
    if (!state) return null;
    const selection = state.selection;
    const range = clampSelectionRange({ from: selection.from, to: selection.to });
    if (!range) return null;
    if (range.from !== range.to) {
      return {
        ...range,
        text: state.doc.textBetween(range.from, range.to, "\n").trim(),
        explicitSelection: true,
      };
    }
    const $from = selection.$from;
    if (!$from.parent?.isTextblock) return null;
    const from = $from.start();
    const to = $from.end();
    return {
      from,
      to,
      text: state.doc.textBetween(from, to, "\n").trim(),
      explicitSelection: false,
    };
  }

  function getPlainContextAround(range: PreviewEditorSelectionRange | null | undefined): {
    after: string;
    before: string;
  } {
    const currentEditor = getEditor();
    const doc = currentEditor?.state?.doc;
    if (!doc || !range) return { before: "", after: "" };
    return {
      before: doc.textBetween(Math.max(0, range.from - 1000), range.from, "\n"),
      after: doc.textBetween(range.to, Math.min(Number(doc.content.size), range.to + 800), "\n"),
    };
  }

  function isActive(name: string, attributes: RichEditorNodeAttrs = {}): boolean {
    void selectionVersion.value;
    return Boolean(getEditor()?.isActive?.(name, attributes));
  }

  function markSelectionChanged(currentEditor = getEditor()): void {
    rememberSelection(currentEditor);
    bumpSelectionVersion();
  }

  function run(
    command: (chain: PreviewEditorCommandChain) => PreviewEditorCommandResult,
    runOptions: PreviewEditorRunOptions = {}
  ): boolean {
    const currentEditor = getEditor();
    if (isReadOnly() || !currentEditor) return false;
    const { restoreSelection = true } = runOptions;
    const scrollTop = getScrollTop();
    const range = restoreSelection ? clampSelectionRange() : null;
    let chain = currentEditor.chain().focus(null, { scrollIntoView: false });
    if (range) {
      chain = chain.setTextSelection(range);
    }
    command(chain).run();
    if (range) {
      savedSelection = range;
    } else {
      rememberSelection(currentEditor);
    }
    bumpSelectionVersion();
    nextTick(() => restoreScrollTop(scrollTop));
    return true;
  }

  return {
    bumpSelectionVersion,
    clampSelectionRange,
    getCurrentSelectedText,
    getCurrentTextBlockRange,
    getPlainContextAround,
    getStateSelectionRange,
    isActive,
    markSelectionChanged,
    rememberSelection,
    restoreSelectionRange,
    run,
    selectionVersion,
    setSavedSelection,
  };
}
