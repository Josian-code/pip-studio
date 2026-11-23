import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { nextTick, onBeforeUnmount, onMounted, watch } from "vue";

import { clearPreviewDocumentInteractionState } from "@/features/content/rich-editor";
import { isDomElement } from "../../lib/dom";
import { shouldKeepPreviewSelectionForOutsideEvent } from "../../lib/previewEvents";
import { streamStepClass } from "../../lib/streamUiState";
import { resetArticleStreamState } from "./useArticleCreationRuntime";
import type { ArticleFormState, ArticleStreamState } from "./articleCreationRuntimeTypes";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";

interface CommandOptions {
  [key: string]: unknown;
}

interface OutsideSelectionEventLike {
  defaultPrevented?: unknown | undefined;
  target?: unknown | undefined;
}

type PageRuntimeCommand = unknown;
interface StageOrder {
  [key: string]: number;
}

type RefLike<T = unknown> = {
  value: T;
};
type RuntimeRoute = {
  fullPath?: unknown | undefined;
  path?: unknown | undefined;
  query?: CommandOptions | undefined;
};
type RuntimeRouter = {
  push?: PageRuntimeCommand | undefined;
  replace?: PageRuntimeCommand | undefined;
};
type PreviewBridgeRuntimeState = {
  clickFocusTimer: number | null;
  inlineEditNode?: unknown | undefined;
  interactionCleanup: (() => unknown) | null;
};
type PreviewActiveHoverRuntimeState = {
  resetPointerState?: PageRuntimeCommand | undefined;
  setActivePreviewBlock?: PageRuntimeCommand | undefined;
};
type StreamEditorRuntimeRef = RefLike<
  | {
      focusLogicalBlock?: PageRuntimeCommand | undefined;
    }
  | null
  | undefined
>;
type PreviewWorkbenchShortcutsRuntime = {
  handle?: PageRuntimeCommand | undefined;
};
type PreviewWorkbenchGlobalEventsRuntime = {
  bind?: PageRuntimeCommand | undefined;
  dispose?: PageRuntimeCommand | undefined;
};
type WriterResultWheelBridgeRuntime = {
  bind?: PageRuntimeCommand | undefined;
  dispose?: PageRuntimeCommand | undefined;
};
type PreviewInlineAutoSaveRuntime = {
  reset?: PageRuntimeCommand | undefined;
  schedule?: PageRuntimeCommand | undefined;
};
type PreviewInlineRefreshRuntime = {
  clearRefreshTimer?: PageRuntimeCommand | undefined;
  reset?: PageRuntimeCommand | undefined;
  scheduleAfterInlineCommit?: PageRuntimeCommand | undefined;
};
type PreviewRefreshRuntime = {
  dispose?: PageRuntimeCommand | undefined;
  freezeCompleted?: PageRuntimeCommand | undefined;
  refresh?: PageRuntimeCommand | undefined;
  reset?: PageRuntimeCommand | undefined;
  schedule?: PageRuntimeCommand | undefined;
};
type PreviewScrollRestoreRuntime = {
  reset?: PageRuntimeCommand | undefined;
};

export type RuntimeCommandOptions = {
  bindStreamEditorScrollBridge: () => unknown;
  clearHoverPreviewNode: () => unknown;
  clearInlineImagesPolling: () => unknown;
  clearPlanImageReplacementFile: () => unknown;
  clearPreviewContextMenu: () => unknown;
  clearPreviewDropIndicator: () => unknown;
  clearPreviewImageResizeControls: () => unknown;
  clearPreviewMoveBlockState: (doc?: unknown) => unknown;
  clearPreviewSelectionState: () => unknown;
  clearPreviewToolbar: () => unknown;
  disposePreviewFrameRenderer: () => unknown;
  disposePreviewScrollSync: () => unknown;
  editingArticleId: RefLike;
  form: Pick<ArticleFormState, "contentFormat">;
  getPreviewDocument: () => Document | null | undefined;
  load: () => unknown;
  previewActions: PreviewActionBridge;
  previewActiveHoverState: PreviewActiveHoverRuntimeState;
  previewBridge: PreviewBridgeRuntimeState;
  previewInlineAutoSave: PreviewInlineAutoSaveRuntime;
  previewInlineRefresh: PreviewInlineRefreshRuntime;
  previewOutsideSelectionKeepSelectors: string[];
  previewRefresh: PreviewRefreshRuntime;
  previewScrollRestore: PreviewScrollRestoreRuntime;
  previewWorkbenchGlobalEvents: PreviewWorkbenchGlobalEventsRuntime;
  previewWorkbenchShortcuts: PreviewWorkbenchShortcutsRuntime;
  resetPreviewFrameState: () => unknown;
  resetPreviewHistory: () => unknown;
  resetScrollSyncState: () => unknown;
  resetStreamTyping: (format?: unknown) => unknown;
  route: RuntimeRoute;
  router: RuntimeRouter;
  setSkipNextRouteLoad: (value: boolean) => void;
  shouldSkipNextRouteLoad: () => boolean;
  showStream: RefLike;
  stageOrder: StageOrder;
  startStreamEditorScrollPolling: () => unknown;
  stream: ArticleStreamState;
  streamEditorRef: StreamEditorRuntimeRef;
  syncPreviewScrollToRatio: (ratio: number, options?: CommandOptions) => unknown;
  useComposedTemplatePreview: RefLike;
  writerResultWheelBridge: WriterResultWheelBridgeRuntime;
};

export function useNewArticlePageRuntimeCommands(options: RuntimeCommandOptions) {
  const host = useWriterWorkbenchHost();
  const previewWorkbenchShortcuts = options.previewWorkbenchShortcuts;
  const previewWorkbenchGlobalEvents = options.previewWorkbenchGlobalEvents;
  const writerResultWheelBridge = options.writerResultWheelBridge;
  const previewInlineAutoSave = options.previewInlineAutoSave;
  const previewInlineRefresh = options.previewInlineRefresh;
  const previewRefresh = options.previewRefresh;
  const previewScrollRestore = options.previewScrollRestore;
  const previewActions = options.previewActions;
  const previewBridge = options.previewBridge;
  const previewActiveHoverState = options.previewActiveHoverState;
  const streamEditorRef = options.streamEditorRef;
  const route = options.route;
  const router = options.router;
  const stream = options.stream;
  const form = options.form;

  function callCommand(command: PageRuntimeCommand, ...args: unknown[]) {
    return typeof command === "function" ? command(...args) : undefined;
  }

  function outsideSelectionEvent(value: unknown): OutsideSelectionEventLike {
    return value && typeof value === "object" ? (value as OutsideSelectionEventLike) : {};
  }

  function handleWorkbenchShortcut(event: unknown, shortcutOptions: CommandOptions = {}) {
    return callCommand(previewWorkbenchShortcuts.handle, event, shortcutOptions);
  }

  function clearPreviewInteractions() {
    if (previewBridge.clickFocusTimer) {
      window.clearTimeout(previewBridge.clickFocusTimer);
      previewBridge.clickFocusTimer = null;
    }
    options.clearHoverPreviewNode();
    options.clearPreviewContextMenu();
    options.clearPreviewImageResizeControls();
    options.clearPreviewDropIndicator();
    options.clearPreviewMoveBlockState();
    if (previewBridge.interactionCleanup) {
      previewBridge.interactionCleanup();
    }
    previewBridge.interactionCleanup = null;
  }

  function clearInlinePreviewEditing(clearOptions: CommandOptions = {}) {
    return previewActions.inlineEditingActions?.["clearInlinePreviewEditing"]?.(clearOptions);
  }

  function schedulePreviewInlineAutoSave(delayMs: unknown = 420) {
    callCommand(previewInlineAutoSave.schedule, delayMs);
  }

  function commitInlinePreviewEdit() {
    return previewActions.inlineEditingActions?.["commitInlinePreviewEdit"]?.() || false;
  }

  function clearPreviewSelectionFromOutside(event: unknown) {
    if (
      shouldKeepPreviewSelectionForOutsideEvent(
        outsideSelectionEvent(event),
        options.previewOutsideSelectionKeepSelectors
      )
    )
      return;
    options.clearPreviewContextMenu();
    options.clearPreviewImageResizeControls();
    if (isDomElement(previewBridge.inlineEditNode)) {
      commitInlinePreviewEdit();
    } else {
      clearInlinePreviewEditing({ restore: false });
    }
    options.clearPreviewSelectionState();
    clearPreviewDocumentInteractionState(options.getPreviewDocument());
  }

  function focusEditorBlockFromPreview(index: unknown) {
    const numericIndex = Number(index);
    if (!Number.isFinite(numericIndex)) return;
    callCommand(previewActiveHoverState.setActivePreviewBlock, numericIndex, { pointerActive: true, apply: false });
    callCommand(streamEditorRef.value?.focusLogicalBlock, numericIndex, {
      behavior: "auto",
      block: "nearest",
      caretPlacement: "start",
      suppressScrollMs: 140,
    });
  }

  function schedulePreviewRefreshAfterInlineCommit(refreshOptions: CommandOptions = {}) {
    callCommand(previewInlineRefresh.scheduleAfterInlineCommit, refreshOptions);
  }

  function startInlinePreviewEditing(target: unknown, editOptions: CommandOptions = {}) {
    return previewActions.inlineEditingActions?.["startInlinePreviewEditing"]?.(target, editOptions);
  }

  function bindPreviewInteractions(doc: unknown) {
    previewActions.interactionBinder?.["bindPreviewInteractions"]?.(doc);
  }

  async function syncNewArticleRoute(articleId: unknown) {
    if (host) return;
    const nextArticleId = Number(articleId || 0);
    if (!Number.isFinite(nextArticleId) || nextArticleId <= 0) return;
    if (
      route.path === "/articles/edit" &&
      String((route.query || {})["contentItemId"] || "") === String(nextArticleId)
    ) {
      return;
    }
    options.setSkipNextRouteLoad(true);
    await callCommand(router.replace, { path: "/creation", query: { itemId: String(nextArticleId) } });
  }

  function resetStream() {
    options.clearInlineImagesPolling();
    options.resetPreviewHistory();
    const nextContentFormat = form.contentFormat || "html";
    options.resetStreamTyping(nextContentFormat);
    resetArticleStreamState(stream, String(nextContentFormat || "html"));
    callCommand(previewRefresh.reset);
    callCommand(previewScrollRestore.reset);
    callCommand(previewInlineRefresh.reset);
    options.resetScrollSyncState();
    options.resetPreviewFrameState();
    callCommand(previewInlineAutoSave.reset);
    callCommand(previewActiveHoverState.resetPointerState);
    options.clearPreviewToolbar();
    clearPreviewInteractions();
    clearInlinePreviewEditing();
    options.syncPreviewScrollToRatio(0, { immediate: true });
  }

  function freezeCompletedPreviewRefresh(durationMs = 1400) {
    callCommand(previewRefresh.freezeCompleted, durationMs);
  }

  async function refreshStreamPreview() {
    await callCommand(previewRefresh.refresh);
  }

  function schedulePreviewRefresh(refreshOptions: CommandOptions = {}) {
    callCommand(previewRefresh.schedule, refreshOptions);
  }

  function stepClass(key: unknown) {
    return streamStepClass(options.stageOrder, String(stream.stage || ""), String(key || ""), {
      completed: Boolean(stream.completed),
      failed: Boolean(stream.failed),
    });
  }

  function openTaskDetail() {
    if (stream.taskId) {
      callCommand(router.push, { path: "/tasks/detail", query: { jobId: String(stream.taskId) } });
    }
  }

  function backToComposer() {
    if (host) return host.back();
    resetStream();
  }

  function handleShellAccountSwitched() {
    if (host) return;
    if (options.editingArticleId.value || options.showStream.value) return;
    options.load();
  }

  watch(
    () => host ? "" : route.fullPath,
    () => {
      if (options.shouldSkipNextRouteLoad()) {
        options.setSkipNextRouteLoad(false);
        return;
      }
      options.load();
    }
  );

  watch(
    () => [Boolean(streamEditorRef.value), options.useComposedTemplatePreview.value, stream.previewDoc],
    () => {
      nextTick(() => options.bindStreamEditorScrollBridge());
    },
    { flush: "post" }
  );

  onMounted(() => {
    callCommand(previewWorkbenchGlobalEvents.bind);
    options.startStreamEditorScrollPolling();
    callCommand(writerResultWheelBridge.bind);
    options.load();
  });

  onBeforeUnmount(() => {
    callCommand(previewWorkbenchGlobalEvents.dispose);
    options.clearInlineImagesPolling();
    callCommand(previewRefresh.dispose);
    callCommand(previewInlineRefresh.clearRefreshTimer);
    options.disposePreviewFrameRenderer();
    options.clearPreviewToolbar();
    clearPreviewInteractions();
    clearInlinePreviewEditing();
    options.disposePreviewScrollSync();
    options.resetStreamTyping(stream.contentFormat || form.contentFormat || "html");
    callCommand(previewScrollRestore.reset);
    if (stream.controller) {
      stream.controller.abort?.();
    }
    callCommand(writerResultWheelBridge.dispose);
    callCommand(previewInlineAutoSave.reset);
    options.clearPlanImageReplacementFile();
  });

  return {
    backToComposer,
    bindPreviewInteractions,
    clearInlinePreviewEditing,
    clearPreviewInteractions,
    clearPreviewSelectionFromOutside,
    commitInlinePreviewEdit,
    focusEditorBlockFromPreview,
    freezeCompletedPreviewRefresh,
    handleShellAccountSwitched,
    handleWorkbenchShortcut,
    openTaskDetail,
    refreshStreamPreview,
    resetStream,
    schedulePreviewInlineAutoSave,
    schedulePreviewRefresh,
    schedulePreviewRefreshAfterInlineCommit,
    startInlinePreviewEditing,
    stepClass,
    syncNewArticleRoute,
  };
}
