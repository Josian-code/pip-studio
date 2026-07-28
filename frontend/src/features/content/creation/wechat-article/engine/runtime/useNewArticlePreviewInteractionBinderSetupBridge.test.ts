import { beforeEach, describe, expect, it, vi } from "vitest";

import { useNewArticlePreviewInteractionBinderSetupBridge } from "./useNewArticlePreviewInteractionBinderSetupBridge";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";

type InteractionBinderSetupOptions = Parameters<typeof useNewArticlePreviewInteractionBinderSetupBridge>[0];
type InteractionBinderSetupCallbacks = InteractionBinderSetupOptions["callbacks"];

const callbackNames = [
  "applyActivePreviewBlock",
  "applyHoverPreviewBlock",
  "applyPreviewDropIndicator",
  "clearHoverPreviewNode",
  "clearIdlePreviewInteractionFrames",
  "clearInlinePreviewEditing",
  "clearPreviewContextMenu",
  "clearPreviewDropIndicator",
  "clearPreviewImageResizeControls",
  "clearPreviewInteractions",
  "clearPreviewMoveBlockState",
  "clearPreviewSelectionState",
  "clearTemplateAssetDragState",
  "closestTemplateAssetPreviewNode",
  "commitInlinePreviewEdit",
  "deleteActivePreviewBlock",
  "deletePreviewImageOnlyAtIndex",
  "ensurePreviewInteractionStyle",
  "ensurePreviewMovableImageBlocks",
  "focusEditorBlockFromPreview",
  "handleWorkbenchShortcut",
  "insertTemplateAssetHtmlIntoSource",
  "movePreviewImageBlock",
  "openPreviewContextMenu",
  "openPreviewImagePlaceholderDialog",
  "openPreviewLargeImageDialog",
  "previewDragPayload",
  "previewDropTargetInfo",
  "previewMoveBlockPayload",
  "previewSourceTargetNode",
  "rememberPreviewInlineSelection",
  "retryInlineImageGeneration",
  "setActivePreviewNode",
  "setHoverPreviewNode",
  "startInlinePreviewEditing",
  "startPreviewMoveBlockDrag",
  "syncPreviewToolbarBlockValue",
];

function callbacks(): InteractionBinderSetupCallbacks {
  return Object.fromEntries(callbackNames.map((name) => [name, vi.fn()])) as unknown as InteractionBinderSetupCallbacks;
}

describe("useNewArticlePreviewInteractionBinderSetupBridge", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
    document.getSelection()?.removeAllRanges();
  });

  it("passes the clicked text target through rememberPreviewInlineSelection", () => {
    document.body.innerHTML = `
      <section data-preview-source-index="0">
        <h1 id="heading">OpenAI</h1>
        <p id="bodyText">正文内容</p>
      </section>
    `;
    const root = document.querySelector("section") as HTMLElement;
    const heading = document.getElementById("heading") as HTMLElement;
    const bodyText = document.getElementById("bodyText") as HTMLElement;
    const previewInteractionBindingState: { cleanup?: (() => void) | null } = {};
    const range = document.createRange();
    range.selectNodeContents(heading);
    document.getSelection()?.removeAllRanges();
    document.getSelection()?.addRange(range);

    const previewActions = {} as PreviewActionBridge;
    const bridgeCallbacks = callbacks();

    useNewArticlePreviewInteractionBinderSetupBridge({
      callbacks: bridgeCallbacks,
      previewActions,
      previewActiveHoverState: {
        clearActivePreviewBlock: vi.fn(),
        getActiveBlockIndex: () => 0,
        getActiveNodeKey: () => "",
        getSelectedImageOnlyIndex: () => null,
        resetPointerState: vi.fn(),
        setActivePreviewBlock: vi.fn(),
        setSelectedImageOnlyIndex: vi.fn(),
      },
      previewBridge: { inlineEditNode: root },
      previewInteractionBindingState,
      previewInlineEditableSelector: "[data-preview-source-index]",
      previewInlineEditEnabled: { value: true },
      previewInteractiveSelector: "[data-preview-source-index]",
      previewOnlyWorkbench: false,
      showTemplateAssetPalette: { value: false },
      streamEditorReady: { value: true },
    });

    expect(previewActions.interactionBinder?.["bindPreviewInteractions"]).toBeDefined();
    previewActions.interactionBinder?.["bindPreviewInteractions"]?.(document);
    bodyText.dispatchEvent(new MouseEvent("click", { bubbles: true }));

    expect(bridgeCallbacks.syncPreviewToolbarBlockValue).toHaveBeenCalledWith(root, bodyText);
    expect(bridgeCallbacks.rememberPreviewInlineSelection).toHaveBeenCalledWith(root, bodyText);
    previewInteractionBindingState.cleanup?.();
  });
});
