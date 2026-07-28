type PreviewHistorySnapshotInput = {
  articleTitle?: unknown | undefined;
  markdown?: unknown | undefined;
};

type PreviewHistorySnapshot = {
  articleTitle: string;
  markdown: string;
};

type PreviewHistoryOptions = {
  maxEntries?: unknown | undefined;
};

function clonePreviewHistorySnapshot(snapshot: PreviewHistorySnapshotInput = {}): PreviewHistorySnapshot {
  return {
    articleTitle: String(snapshot.articleTitle || ""),
    markdown: String(snapshot.markdown || ""),
  };
}

function samePreviewHistorySnapshot(left: PreviewHistorySnapshotInput, right: PreviewHistorySnapshotInput): boolean {
  return (
    String(left?.articleTitle || "") === String(right?.articleTitle || "") &&
    String(left?.markdown || "") === String(right?.markdown || "")
  );
}

function pushPreviewHistoryEntry(
  stack: PreviewHistorySnapshot[],
  snapshot: PreviewHistorySnapshotInput,
  maxEntries: number
): void {
  const normalized = clonePreviewHistorySnapshot(snapshot);
  const last = stack[stack.length - 1];
  if (last && samePreviewHistorySnapshot(last, normalized)) return;
  stack.push(normalized);
  if (stack.length > maxEntries) {
    stack.shift();
  }
}

export function createPreviewHistory(options: PreviewHistoryOptions = {}) {
  const maxEntries = Math.max(1, Number(options.maxEntries) || 80);
  let undoStack: PreviewHistorySnapshot[] = [];
  let redoStack: PreviewHistorySnapshot[] = [];
  let transientRedoHtml = "";

  return {
    cloneSnapshot: clonePreviewHistorySnapshot,

    reset() {
      undoStack = [];
      redoStack = [];
      transientRedoHtml = "";
    },

    rememberBaseline(snapshot: PreviewHistorySnapshotInput) {
      pushPreviewHistoryEntry(undoStack, snapshot, maxEntries);
      redoStack = [];
      transientRedoHtml = "";
    },

    pushUndo(snapshot: PreviewHistorySnapshotInput) {
      pushPreviewHistoryEntry(undoStack, snapshot, maxEntries);
    },

    pushRedo(snapshot: PreviewHistorySnapshotInput) {
      pushPreviewHistoryEntry(redoStack, snapshot, maxEntries);
    },

    popUndo() {
      return undoStack.pop() || null;
    },

    popRedo() {
      return redoStack.pop() || null;
    },

    setTransientRedoHtml(html: unknown) {
      transientRedoHtml = String(html || "");
    },

    clearTransientRedoHtml() {
      transientRedoHtml = "";
    },

    get transientRedoHtml() {
      return transientRedoHtml;
    },

    get hasUndo() {
      return undoStack.length > 0;
    },

    get hasRedo() {
      return redoStack.length > 0;
    },

    get canRedo() {
      return Boolean(transientRedoHtml || redoStack.length);
    },
  };
}
