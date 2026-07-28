import { usePreviewScrollRestore } from "./usePreviewScrollRuntime";
import type { PreviewScrollRestoreOptions } from "./usePreviewScrollRuntime";
import {
  usePreviewInsertTargetCaptureActions,
  usePreviewInsertTargetState,
  usePreviewToolbarInteractionState,
  useWriterResultWheelBridge,
} from "./usePreviewWorkbenchRuntime";
import type {
  PreviewInsertTargetCaptureOptions,
  PreviewInsertTargetStateOptions,
  PreviewToolbarInteractionStateOptions,
} from "./usePreviewWorkbenchRuntime";
import { useNewArticlePreviewToolbarActions } from "./useNewArticlePreviewToolbarActions";
import type { NewArticlePreviewToolbarActionsOptions } from "./useNewArticlePreviewToolbarActions";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";

type RuntimeCompatibleOption<T> = T extends ((...args: infer Args) => unknown) | undefined
  ? ((...args: Args) => unknown) | undefined
  : T;

type RuntimeCompatibleToolbarOptions = Omit<
  {
    [Key in keyof NewArticlePreviewToolbarActionsOptions]: RuntimeCompatibleOption<
      NewArticlePreviewToolbarActionsOptions[Key]
    >;
  },
  "previewActions"
> & {
  previewActions?: PreviewActionBridge | undefined;
};

type RuntimeCompatibleInsertTargetStateOptions = Omit<
  PreviewInsertTargetStateOptions,
  "captureInlineInsertSnapshot" | "captureInsertTargetIndex"
> & {
  captureInlineInsertSnapshot?: (() => unknown) | undefined;
  captureInsertTargetIndex?: (() => unknown) | undefined;
};

type NewArticlePreviewToolbarWorkbenchBridgeOptions = RuntimeCompatibleToolbarOptions &
  PreviewInsertTargetCaptureOptions &
  RuntimeCompatibleInsertTargetStateOptions &
  PreviewScrollRestoreOptions &
  PreviewToolbarInteractionStateOptions;

export function useNewArticlePreviewToolbarWorkbenchBridge(options: NewArticlePreviewToolbarWorkbenchBridgeOptions) {
  const previewToolbarInteraction = usePreviewToolbarInteractionState({
    palette: options.palette,
    getInlineEditNode: options.getInlineEditNode,
    rememberInlineSelection: options.rememberInlineSelection,
    restoreSelection: options.restoreSelection,
  });
  const previewInsertTargetCaptureActions = usePreviewInsertTargetCaptureActions({
    stream: options.stream,
    toolbarInteraction: previewToolbarInteraction,
    getInlineEditNode: options.getInlineEditNode,
    getActiveBlockIndex: options.getActiveBlockIndex,
  });
  const previewInsertTargetState = usePreviewInsertTargetState({
    captureInsertTargetIndex: () => previewInsertTargetCaptureActions.captureInsertTargetIndex(),
    captureInlineInsertSnapshot: () => previewInsertTargetCaptureActions.captureInlineInsertSnapshot(),
  } as PreviewInsertTargetStateOptions);

  const toolbarHandlers = useNewArticlePreviewToolbarActions({
    ...options,
    closePalette: () => previewToolbarInteraction.closePalette(),
  } as NewArticlePreviewToolbarActionsOptions);

  const previewScrollRestore = usePreviewScrollRestore({
    getPreviewScrollElement: options.getPreviewScrollElement,
    cancelPreviewSmoothScroll: options.cancelPreviewSmoothScroll,
    setPreviewScrollLockUntil: options.setPreviewScrollLockUntil,
    setPreviewScrollRatio: options.setPreviewScrollRatio,
  });
  const writerResultWheelBridge = useWriterResultWheelBridge();

  return {
    ...toolbarHandlers,
    applyPendingPreviewScrollRestore: previewScrollRestore.apply,
    previewInsertTargetCaptureActions,
    previewInsertTargetState,
    previewScrollRestore,
    previewToolbarInteraction,
    queuePreviewScrollRestore: previewScrollRestore.queue,
    restorePreviewAndPageScroll: previewScrollRestore.restore,
    writerResultWheelBridge,
  };
}
