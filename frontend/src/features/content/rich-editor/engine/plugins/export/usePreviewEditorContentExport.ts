import { copyNodeContentsNative, hasCopyableContent } from "../../core/nativeCopy";

type PreviewEditorLike = {
  view?: {
    dom?: HTMLElement | null | undefined;
  };
  commands: {
    focus: (
      position?: "all" | "end" | "start" | boolean | number | null | undefined,
      options?: { scrollIntoView?: boolean }
    ) => void;
  };
};

type PreviewEditorContentExportNotify = {
  warning: (message: string) => void;
  success: (message: string) => void;
  error: (message: string) => void;
};

type PreviewEditorContentExportOptions = {
  getEditor: () => PreviewEditorLike | null | undefined;
  getScrollHost: () => HTMLElement | null | undefined;
  notify: PreviewEditorContentExportNotify;
};

export function usePreviewEditorContentExport(options: Partial<PreviewEditorContentExportOptions> = {}) {
  const { getEditor, getScrollHost } = options;
  const notify = options.notify || {
    error: () => {},
    success: () => {},
    warning: () => {},
  };

  function resolveEditorCopyRoot() {
    const editor = getEditor?.();
    const scrollHost = getScrollHost?.();
    return scrollHost?.querySelector?.<HTMLElement>(".article-preview-editor-prose") || editor?.view?.dom || null;
  }

  function copyArticleContent() {
    const editor = getEditor?.();
    const root = resolveEditorCopyRoot();
    if (!editor || !hasCopyableContent(root)) {
      notify.warning("正文为空，暂时没有可复制的内容。");
      return;
    }
    const copied = copyNodeContentsNative(root, {
      beforeSelect() {
        editor.commands.focus(undefined, { scrollIntoView: false });
      },
    });
    if (copied) {
      notify.success("正文已复制。");
      return;
    }
    notify.error("复制失败，请点进正文后使用 Command+A 复制。");
  }

  return {
    copyArticleContent,
  };
}
