import { nextTick } from "vue";

import { usePreviewInlineRefreshState } from "./usePreviewInlineRuntime";
import type { PreviewInlineRefreshStateOptions } from "./usePreviewInlineRuntime";

type PreviewRefreshHandle = {
  bindAutoSchedule: (options: { onMarkdownChanged: () => Promise<void>; shouldSkip: () => boolean }) => void;
};

type PreviewInlineRefreshOptions = PreviewInlineRefreshStateOptions;

type PreviewAutoRefreshBridgeOptions = PreviewInlineRefreshOptions & {
  getShouldAutoScroll: () => boolean;
  handleStreamEditorScroll: () => void;
  isPreviewOnlyWorkbench: () => boolean;
  previewRefresh: PreviewRefreshHandle;
  scrollStreamingOutputToBottom: () => void;
  setShouldAutoScroll: (value: boolean) => void;
};

export function useNewArticlePreviewAutoRefreshBridge(options: PreviewAutoRefreshBridgeOptions) {
  const previewInlineRefresh = usePreviewInlineRefreshState({
    hasInlineEditNode: options.hasInlineEditNode,
    isStreamingHtml: options.isStreamingHtml,
    schedulePreviewRefresh: options.schedulePreviewRefresh,
  });

  options.previewRefresh.bindAutoSchedule({
    shouldSkip: () => previewInlineRefresh.shouldSkipLivePreviewRefresh(),
    onMarkdownChanged: async () => {
      if (!options.getShouldAutoScroll()) return;
      await nextTick();
      options.scrollStreamingOutputToBottom();
      if (!options.isPreviewOnlyWorkbench()) {
        options.handleStreamEditorScroll();
      }
      options.setShouldAutoScroll(false);
    },
  });

  return previewInlineRefresh;
}
