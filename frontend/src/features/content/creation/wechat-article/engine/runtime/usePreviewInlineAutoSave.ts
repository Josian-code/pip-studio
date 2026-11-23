import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import type { StreamDraftState } from "./previewInlineTypes";

export type PreviewInlineAutoSaveOptions = {
  stream?: StreamDraftState | undefined;
  isSaving?: (() => boolean) | undefined;
  isManualDraft?: (() => boolean) | undefined;
  needsSync?: (() => boolean) | undefined;
  saveDraft?: ((options?: { silent?: boolean }) => Promise<unknown> | unknown) | undefined;
};

export function usePreviewInlineAutoSave(options: PreviewInlineAutoSaveOptions = {}) {
  const host = useWriterWorkbenchHost();
  const stream = options.stream;
  const isSaving = options.isSaving || (() => false);
  const isManualDraft = options.isManualDraft || (() => false);
  const needsSync = options.needsSync || (() => false);
  const saveDraft = options.saveDraft || (async () => false);

  let timer: number | null = null;
  let pending = false;

  function shouldAutoSave() {
    if (host && (host.readOnly.value || host.saving.value)) return false;
    if (stream?.active || isSaving()) return false;
    if (!stream?.articleId && isManualDraft()) return false;
    const hasContent = Boolean(
      String(stream?.markdown || "").trim() || String(stream?.articleTitle || stream?.persistedTitle || "").trim()
    );
    if (!hasContent) return false;
    if (!stream?.articleId) return true;
    return needsSync();
  }

  function clear() {
    if (timer) {
      window.clearTimeout(timer);
      timer = null;
    }
  }

  function schedule(delayMs = 420) {
    if (!shouldAutoSave()) return;
    pending = true;
    clear();
    timer = window.setTimeout(
      async () => {
        timer = null;
        if (!pending) return;
        if (isSaving()) {
          schedule(700);
          return;
        }
        pending = false;
        if (shouldAutoSave()) {
          await saveDraft({ silent: true });
        }
      },
      Math.max(0, Number(delayMs) || 0)
    );
  }

  function reset() {
    clear();
    pending = false;
  }

  return {
    clear,
    reset,
    schedule,
    shouldAutoSave,
  };
}
