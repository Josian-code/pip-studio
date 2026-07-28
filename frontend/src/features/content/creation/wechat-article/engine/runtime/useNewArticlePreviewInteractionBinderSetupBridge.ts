import { ensureInlineImageRetryButtons } from "../../lib/previewInlineImageRetry";
import {
  type PreviewInteractionBinderBridgeOptions,
  useNewArticlePreviewInteractionBinderActions,
} from "./useNewArticlePreviewInteractionBinderActions";
import type { PreviewActiveHoverStateBridge } from "./useNewArticlePreviewInteractionBinderActions";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";
import { isDomElement } from "../../lib/dom";

type RuntimeCallback = unknown;
type RefLike<T = unknown> = {
  value: T;
};

type PreviewInteractionCallbackName =
  | "applyActivePreviewBlock"
  | "applyHoverPreviewBlock"
  | "applyPreviewDropIndicator"
  | "clearHoverPreviewNode"
  | "clearIdlePreviewInteractionFrames"
  | "clearInlinePreviewEditing"
  | "clearPreviewContextMenu"
  | "clearPreviewDropIndicator"
  | "clearPreviewImageResizeControls"
  | "clearPreviewInteractions"
  | "clearPreviewMoveBlockState"
  | "clearPreviewSelectionState"
  | "clearTemplateAssetDragState"
  | "closestTemplateAssetPreviewNode"
  | "commitInlinePreviewEdit"
  | "deleteActivePreviewBlock"
  | "deletePreviewImageOnlyAtIndex"
  | "ensurePreviewInteractionStyle"
  | "ensurePreviewMovableImageBlocks"
  | "focusEditorBlockFromPreview"
  | "handleWorkbenchShortcut"
  | "insertTemplateAssetHtmlIntoSource"
  | "movePreviewImageBlock"
  | "openPreviewContextMenu"
  | "openPreviewImagePlaceholderDialog"
  | "openPreviewLargeImageDialog"
  | "previewDragPayload"
  | "previewDropTargetInfo"
  | "previewMoveBlockPayload"
  | "previewSourceTargetNode"
  | "rememberPreviewInlineSelection"
  | "retryInlineImageGeneration"
  | "setActivePreviewNode"
  | "setHoverPreviewNode"
  | "startInlinePreviewEditing"
  | "startPreviewMoveBlockDrag"
  | "syncPreviewToolbarBlockValue";

type PreviewInteractionBinderSetupCallbacks = Record<PreviewInteractionCallbackName, RuntimeCallback>;
type PreviewMoveBlockPayloadResult = ReturnType<PreviewInteractionBinderBridgeOptions["previewMoveBlockPayload"]>;
type PreviewDragPayloadResult = ReturnType<PreviewInteractionBinderBridgeOptions["previewDragPayload"]>;
type PreviewDropTargetInfoResult = ReturnType<PreviewInteractionBinderBridgeOptions["previewDropTargetInfo"]>;

type PreviewInteractionBinderSetupBridgeOptions = {
  callbacks: PreviewInteractionBinderSetupCallbacks;
  previewActions: PreviewActionBridge;
  previewActiveHoverState: PreviewActiveHoverStateBridge;
  previewBridge: PreviewInteractionBinderBridgeOptions["previewBridge"];
  previewInteractionBindingState: PreviewInteractionBinderBridgeOptions["previewInteractionBindingState"];
  previewInlineEditableSelector: string;
  previewInlineEditEnabled: RefLike<boolean>;
  previewInteractiveSelector: string;
  previewOnlyWorkbench: boolean;
  showTemplateAssetPalette: RefLike<boolean>;
  streamEditorReady: RefLike<boolean>;
};

function elementOrNull(value: unknown): Element | null {
  return isDomElement(value) ? value : null;
}

function promiseVoid(value: unknown): void | Promise<void> {
  if (!value || typeof value !== "object") return undefined;
  const then = Reflect.get(value, "then");
  return typeof then === "function" ? Promise.resolve(value).then(() => undefined) : undefined;
}

function moveBlockPayload(value: unknown): PreviewMoveBlockPayloadResult {
  if (!value || typeof value !== "object") return null;
  return {
    sourceIndex: Reflect.get(value, "sourceIndex"),
  };
}

function dragPayload(value: unknown): PreviewDragPayloadResult {
  if (!value || typeof value !== "object") return null;
  return {
    componentId: Reflect.get(value, "componentId"),
    componentOrigin: Reflect.get(value, "componentOrigin"),
    html: Reflect.get(value, "html"),
  };
}

function dropTargetInfo(value: unknown): PreviewDropTargetInfoResult {
  if (!value || typeof value !== "object") return {};
  const placement = Reflect.get(value, "placement");
  return {
    placement: placement === "before" || placement === "after" || typeof placement === "string" ? placement : undefined,
    targetBlockCount: Reflect.get(value, "targetBlockCount"),
    targetIndex: Reflect.get(value, "targetIndex"),
    targetNode: Reflect.get(value, "targetNode"),
  };
}

export function useNewArticlePreviewInteractionBinderSetupBridge(options: PreviewInteractionBinderSetupBridgeOptions) {
  const {
    callbacks,
    previewActions,
    previewActiveHoverState,
    previewBridge,
    previewInteractionBindingState,
    previewInlineEditableSelector,
    previewInlineEditEnabled,
    previewInteractiveSelector,
    previewOnlyWorkbench,
    showTemplateAssetPalette,
    streamEditorReady,
  } = options;
  const callback = (name: PreviewInteractionCallbackName) => callbacks[name];
  const call = (name: PreviewInteractionCallbackName, ...args: unknown[]) => {
    const fn = callback(name);
    return typeof fn === "function" ? fn(...args) : undefined;
  };

  useNewArticlePreviewInteractionBinderActions({
    previewActions,
    previewBridge,
    previewActiveHoverState,
    previewInteractionBindingState,
    previewInteractiveSelector,
    previewInlineEditableSelector,
    isInlineEditEnabled: () => previewInlineEditEnabled.value,
    isPreviewOnlyWorkbench: () => previewOnlyWorkbench,
    isStreamEditorReady: () => streamEditorReady.value,
    shouldShowTemplateAssetPalette: () => showTemplateAssetPalette.value,
    closestTemplateAssetPreviewNode: (node) => elementOrNull(call("closestTemplateAssetPreviewNode", node)) || node,
    clearPreviewInteractions: () => {
      call("clearPreviewInteractions");
    },
    clearInlinePreviewEditing: (clearOptions) => {
      call("clearInlinePreviewEditing", clearOptions);
    },
    ensurePreviewInteractionStyle: (doc) => {
      call("ensurePreviewInteractionStyle", doc);
    },
    ensureInlineImageRetryButtons: (doc) => ensureInlineImageRetryButtons(doc),
    ensurePreviewMovableImageBlocks: (doc) => {
      call("ensurePreviewMovableImageBlocks", doc);
    },
    retryInlineImageGeneration: (slot) => promiseVoid(call("retryInlineImageGeneration", slot)),
    clearPreviewContextMenu: () => call("clearPreviewContextMenu"),
    clearPreviewImageResizeControls: () => call("clearPreviewImageResizeControls"),
    commitInlinePreviewEdit: () => Boolean(call("commitInlinePreviewEdit")),
    clearPreviewSelectionState: () => call("clearPreviewSelectionState"),
    openPreviewImagePlaceholderDialog: (block) => Boolean(call("openPreviewImagePlaceholderDialog", block)),
    setActivePreviewNode: (node) => {
      call("setActivePreviewNode", node);
    },
    openPreviewLargeImageDialog: (image) => Boolean(call("openPreviewLargeImageDialog", image)),
    startInlinePreviewEditing: (target, editOptions) => {
      call("startInlinePreviewEditing", target, editOptions);
    },
    syncPreviewToolbarBlockValue: (node, target) => call("syncPreviewToolbarBlockValue", node, target),
    focusEditorBlockFromPreview: (index: unknown) => call("focusEditorBlockFromPreview", index),
    previewSourceTargetNode: (event) => call("previewSourceTargetNode", event),
    openPreviewContextMenu: (doc, target, event) => {
      call("openPreviewContextMenu", doc, target, event);
    },
    setHoverPreviewNode: (node) => {
      call("setHoverPreviewNode", node);
    },
    clearHoverPreviewNode: () => call("clearHoverPreviewNode"),
    startPreviewMoveBlockDrag: (event, moveNode) => {
      call("startPreviewMoveBlockDrag", event, moveNode);
    },
    previewMoveBlockPayload: (event) => moveBlockPayload(call("previewMoveBlockPayload", event)),
    previewDragPayload: (event) => dragPayload(call("previewDragPayload", event)),
    previewDropTargetInfo: (event) => dropTargetInfo(call("previewDropTargetInfo", event)),
    applyActivePreviewBlock: () => call("applyActivePreviewBlock"),
    applyHoverPreviewBlock: () => call("applyHoverPreviewBlock"),
    applyPreviewDropIndicator: (targetNode, placement) => {
      call("applyPreviewDropIndicator", targetNode, placement);
    },
    clearPreviewDropIndicator: () => call("clearPreviewDropIndicator"),
    movePreviewImageBlock: (sourceIndex: unknown, targetIndex: unknown, placement: unknown) =>
      Boolean(call("movePreviewImageBlock", sourceIndex, targetIndex, placement)),
    clearPreviewMoveBlockState: (doc) => {
      call("clearPreviewMoveBlockState", doc);
    },
    insertTemplateAssetHtmlIntoSource: (html, insertOptions) =>
      Boolean(call("insertTemplateAssetHtmlIntoSource", html, insertOptions)),
    clearTemplateAssetDragState: () => call("clearTemplateAssetDragState"),
    handleWorkbenchShortcut: (event, shortcutOptions) =>
      Boolean(call("handleWorkbenchShortcut", event, shortcutOptions)),
    deletePreviewImageOnlyAtIndex: (index) => Boolean(call("deletePreviewImageOnlyAtIndex", index)),
    deleteActivePreviewBlock: () => Boolean(call("deleteActivePreviewBlock")),
    rememberPreviewInlineSelection: (node, target) => Boolean(call("rememberPreviewInlineSelection", node, target)),
    clearIdlePreviewInteractionFrames: (doc) => {
      call("clearIdlePreviewInteractionFrames", doc);
    },
  });
}
