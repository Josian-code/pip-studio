import type { NewArticlePageLifecycleCommands } from "./useNewArticlePageLifecycleBridge";

type CommandArgs<Key extends keyof NewArticlePageLifecycleCommands> = NewArticlePageLifecycleCommands[Key] extends (
  ...args: infer Args
) => unknown
  ? Args
  : never;

export function useNewArticlePageCommandDelegates(getPageCommands: () => NewArticlePageLifecycleCommands | null) {
  const pageCommands = () => getPageCommands() as NewArticlePageLifecycleCommands;

  function handleWorkbenchShortcut(
    event: CommandArgs<"handleWorkbenchShortcut">[0],
    options: CommandArgs<"handleWorkbenchShortcut">[1] = {}
  ) {
    return pageCommands().handleWorkbenchShortcut(event, options);
  }

  function clearPreviewInteractions() {
    pageCommands().clearPreviewInteractions();
  }

  function clearInlinePreviewEditing(options: CommandArgs<"clearInlinePreviewEditing">[0] = {}) {
    return pageCommands().clearInlinePreviewEditing(options);
  }

  function schedulePreviewInlineAutoSave(delayMs: CommandArgs<"schedulePreviewInlineAutoSave">[0] = 420) {
    pageCommands().schedulePreviewInlineAutoSave(delayMs);
  }

  function clearPreviewSelectionFromOutside(event: CommandArgs<"clearPreviewSelectionFromOutside">[0]) {
    pageCommands().clearPreviewSelectionFromOutside(event);
  }

  function focusEditorBlockFromPreview(index: CommandArgs<"focusEditorBlockFromPreview">[0]) {
    pageCommands().focusEditorBlockFromPreview(index);
  }

  function schedulePreviewRefreshAfterInlineCommit(
    options: CommandArgs<"schedulePreviewRefreshAfterInlineCommit">[0] = {}
  ) {
    pageCommands().schedulePreviewRefreshAfterInlineCommit(options);
  }

  function commitInlinePreviewEdit() {
    return pageCommands().commitInlinePreviewEdit();
  }

  function startInlinePreviewEditing(
    target: CommandArgs<"startInlinePreviewEditing">[0],
    options: CommandArgs<"startInlinePreviewEditing">[1] = {}
  ) {
    return pageCommands().startInlinePreviewEditing(target, options);
  }

  function bindPreviewInteractions(doc: CommandArgs<"bindPreviewInteractions">[0]) {
    pageCommands().bindPreviewInteractions(doc);
  }

  async function syncNewArticleRoute(articleId: CommandArgs<"syncNewArticleRoute">[0]) {
    await pageCommands().syncNewArticleRoute(articleId);
  }

  function resetStream() {
    pageCommands().resetStream();
  }

  function freezeCompletedPreviewRefresh(durationMs = 1400) {
    pageCommands().freezeCompletedPreviewRefresh(durationMs);
  }

  async function refreshStreamPreview() {
    await pageCommands().refreshStreamPreview();
  }

  function schedulePreviewRefresh(options: CommandArgs<"schedulePreviewRefresh">[0] = {}) {
    pageCommands().schedulePreviewRefresh(options);
  }

  function stepClass(key: CommandArgs<"stepClass">[0]) {
    return pageCommands().stepClass(key);
  }

  function openTaskDetail() {
    pageCommands().openTaskDetail();
  }

  function backToComposer() {
    pageCommands().backToComposer();
  }

  function handleShellAccountSwitched() {
    pageCommands().handleShellAccountSwitched();
  }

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
