import { usePreviewHistoryActions } from "./usePreviewEditingRuntime";
import type { PreviewHistoryActionsOptions } from "./usePreviewEditingRuntime";

type PreviewHistoryOptions = PreviewHistoryActionsOptions;

type PreviewBridgeState = {
  inlineEditNode: HTMLElement | null;
  inlineOriginalHtml: string;
  inlineOriginalOuterHtml: string;
};

type PreviewInlineRefreshHandle = {
  setCommitLockUntil: (value: number) => void;
};

type PreviewRefreshHandle = {
  markUserEdited: () => void;
};

type PreviewHistoryBridgeOptions = Omit<
  PreviewHistoryOptions,
  | "getInlineEditNode"
  | "getInlineOriginalHtml"
  | "getInlineOriginalOuterHtml"
  | "markPreviewUserEdited"
  | "setInlineCommitLockUntil"
> & {
  getPreviewInlineRefresh: () => PreviewInlineRefreshHandle;
  getPreviewRefresh: () => PreviewRefreshHandle;
  previewBridge: PreviewBridgeState;
};

export function useNewArticlePreviewHistoryBridge(options: PreviewHistoryBridgeOptions) {
  const { getPreviewInlineRefresh, getPreviewRefresh, previewBridge, ...historyOptions } = options;

  return usePreviewHistoryActions({
    ...historyOptions,
    getInlineEditNode: () => previewBridge.inlineEditNode,
    getInlineOriginalHtml: () => previewBridge.inlineOriginalHtml,
    getInlineOriginalOuterHtml: () => previewBridge.inlineOriginalOuterHtml,
    markPreviewUserEdited: () => getPreviewRefresh().markUserEdited(),
    setInlineCommitLockUntil: (value) => getPreviewInlineRefresh().setCommitLockUntil(value),
  });
}
