import { beforeEach, describe, expect, it, vi } from "vitest";

import { usePreviewInteractionBinder } from "./usePreviewInteractionBinder";

describe("usePreviewInteractionBinder", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it.each([{ button: 2 }, { button: 0, ctrlKey: true }])("keeps the selection menu open on release: %o", async (gesture) => {
    document.body.innerHTML = '<p data-preview-source-index="0">选中的正文</p>';
    const paragraph = document.querySelector("p")!;
    const selection = document.getSelection()!;
    selection.selectAllChildren(paragraph);
    const state: { cleanup?: () => void } = {};
    const openPreviewContextMenu = vi.fn();
    const clearPreviewContextMenu = vi.fn();
    try {
      usePreviewInteractionBinder({
        state,
        isInlineEditEnabled: () => true,
        getInlineEditableSelector: () => "[data-preview-source-index]",
        previewSourceTargetNode: () => paragraph,
        openPreviewContextMenu,
        clearPreviewContextMenu,
      }).bindPreviewInteractions(document);
      clearPreviewContextMenu.mockClear();
      paragraph.dispatchEvent(new MouseEvent("contextmenu", { bubbles: true, ...gesture }));
      paragraph.dispatchEvent(new MouseEvent("mouseup", { bubbles: true, ...gesture }));
      await new Promise((resolve) => window.setTimeout(resolve, 0));
      expect(openPreviewContextMenu).toHaveBeenCalledOnce();
      expect(clearPreviewContextMenu).not.toHaveBeenCalled();
      expect(selection.toString()).toBe("选中的正文");
    } finally {
      state.cleanup?.();
      selection.removeAllRanges();
    }
  });

  it("keeps iframe toolbar clicks from clearing preview selection", () => {
    const doc = document;
    const state = {};
    doc.body.innerHTML = '<div id="pip-preview-toolbar"><select data-preview-command="font-size"></select></div>';
    const clearPreviewSelectionState = vi.fn();
    const clearInlinePreviewEditing = vi.fn();

    usePreviewInteractionBinder({
      state,
      clearPreviewSelectionState,
      clearInlinePreviewEditing,
    }).bindPreviewInteractions(doc);
    clearPreviewSelectionState.mockClear();
    clearInlinePreviewEditing.mockClear();

    doc.querySelector("select")?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

    expect(clearPreviewSelectionState).not.toHaveBeenCalled();
    expect(clearInlinePreviewEditing).not.toHaveBeenCalled();
    (state as { cleanup?: () => void }).cleanup?.();
  });

  it("starts inline editing after mouseup while preserving selected preview text", async () => {
    const doc = document;
    const state = {};
    doc.body.innerHTML = '<p data-preview-source-index="0">这是一段正文内容</p>';
    const paragraph = doc.querySelector("p") as HTMLElement;
    const text = paragraph.firstChild as Text;
    const range = doc.createRange();
    range.setStart(text, 0);
    range.setEnd(text, 4);
    const selection = window.getSelection()!;
    selection.removeAllRanges();
    selection.addRange(range);

    const startInlinePreviewEditing = vi.fn();
    const rememberPreviewInlineSelection = vi.fn(() => true);
    const setActivePreviewNode = vi.fn();

    usePreviewInteractionBinder({
      state,
      getInteractiveSelector: () => "[data-preview-source-index]",
      getInlineEditableSelector: () => "[data-preview-source-index]",
      isInlineEditEnabled: () => true,
      startInlinePreviewEditing,
      rememberPreviewInlineSelection,
      setActivePreviewNode,
    }).bindPreviewInteractions(doc);

    paragraph.dispatchEvent(new MouseEvent("mouseup", { bubbles: true }));
    await new Promise((resolve) => window.setTimeout(resolve, 0));

    expect(startInlinePreviewEditing).toHaveBeenCalledWith(
      paragraph,
      expect.objectContaining({
        placeCaret: false,
        preserveSelection: true,
      })
    );
    expect(rememberPreviewInlineSelection).toHaveBeenCalledWith(paragraph);
    expect(setActivePreviewNode).toHaveBeenCalledWith(paragraph);
    expect(selection.toString()).toBe("这是一段");
    (state as { cleanup?: () => void }).cleanup?.();
  });

  it("prevents the click emitted after selecting text from collapsing selection", async () => {
    const doc = document;
    const state = {};
    doc.body.innerHTML = '<p data-preview-source-index="0">这是一段正文内容</p>';
    const paragraph = doc.querySelector("p") as HTMLElement;
    const text = paragraph.firstChild as Text;
    const range = doc.createRange();
    range.setStart(text, 0);
    range.setEnd(text, 4);
    const selection = window.getSelection()!;
    selection.removeAllRanges();
    selection.addRange(range);

    const startInlinePreviewEditing = vi.fn();
    const rememberPreviewInlineSelection = vi.fn(() => true);

    usePreviewInteractionBinder({
      state,
      getInteractiveSelector: () => "[data-preview-source-index]",
      getInlineEditableSelector: () => "[data-preview-source-index]",
      isInlineEditEnabled: () => true,
      startInlinePreviewEditing,
      rememberPreviewInlineSelection,
    }).bindPreviewInteractions(doc);

    paragraph.dispatchEvent(new MouseEvent("mouseup", { bubbles: true, cancelable: true }));
    await new Promise((resolve) => window.setTimeout(resolve, 0));
    const clickEvent = new MouseEvent("click", { bubbles: true, cancelable: true });
    startInlinePreviewEditing.mockClear();
    paragraph.dispatchEvent(clickEvent);

    expect(clickEvent.defaultPrevented).toBe(true);
    expect(startInlinePreviewEditing).toHaveBeenCalledWith(
      paragraph,
      expect.objectContaining({
        placeCaret: false,
        preserveSelection: true,
      })
    );
    expect(rememberPreviewInlineSelection).toHaveBeenCalledWith(paragraph);
    expect(selection.toString()).toBe("这是一段");
    (state as { cleanup?: () => void }).cleanup?.();
  });

  it("does not refresh hover frames while preview text is selected", () => {
    const doc = document;
    const state = {};
    doc.body.innerHTML = '<p data-preview-source-index="0">这是一段正文内容</p>';
    const paragraph = doc.querySelector("p") as HTMLElement;
    const text = paragraph.firstChild as Text;
    const range = doc.createRange();
    range.setStart(text, 0);
    range.setEnd(text, 4);
    const selection = window.getSelection()!;
    selection.removeAllRanges();
    selection.addRange(range);

    const setHoverPreviewNode = vi.fn();

    usePreviewInteractionBinder({
      state,
      getInteractiveSelector: () => "[data-preview-source-index]",
      setHoverPreviewNode,
    }).bindPreviewInteractions(doc);

    paragraph.dispatchEvent(new MouseEvent("pointermove", { bubbles: true }));

    expect(setHoverPreviewNode).not.toHaveBeenCalled();
    expect(paragraph.classList.contains("is-preview-hover")).toBe(false);
    expect(selection.toString()).toBe("这是一段");
    (state as { cleanup?: () => void }).cleanup?.();
  });

  it("syncs toolbar block value from the clicked editable preview node", () => {
    const doc = document;
    const state = {};
    doc.body.innerHTML = '<p data-preview-source-index="0">正文段落</p><h1 data-preview-source-index="1">标题字</h1>';
    const paragraph = doc.querySelector("p") as HTMLElement;
    const heading = doc.querySelector("h1") as HTMLElement;
    const syncPreviewToolbarBlockValue = vi.fn();

    usePreviewInteractionBinder({
      state,
      getInlineEditNode: () => heading,
      getInteractiveSelector: () => "[data-preview-source-index]",
      getInlineEditableSelector: () => "[data-preview-source-index]",
      isInlineEditEnabled: () => true,
      syncPreviewToolbarBlockValue,
    }).bindPreviewInteractions(doc);

    paragraph.dispatchEvent(new MouseEvent("click", { bubbles: true }));

    expect(syncPreviewToolbarBlockValue).toHaveBeenCalledWith(paragraph, paragraph);
    (state as { cleanup?: () => void }).cleanup?.();
  });

  it("keeps clicked body text as the final toolbar sync after inline editing starts", () => {
    const doc = document;
    const state = {};
    doc.body.innerHTML = '<p data-preview-source-index="0">正文段落</p><h1 data-preview-source-index="1">标题字</h1>';
    const paragraph = doc.querySelector("p") as HTMLElement;
    const heading = doc.querySelector("h1") as HTMLElement;
    const syncPreviewToolbarBlockValue = vi.fn();
    const rememberPreviewInlineSelection = vi.fn(() => true);
    const startInlinePreviewEditing = vi.fn(() => {
      syncPreviewToolbarBlockValue(heading, heading);
    });

    usePreviewInteractionBinder({
      state,
      getInteractiveSelector: () => "[data-preview-source-index]",
      getInlineEditableSelector: () => "[data-preview-source-index]",
      isInlineEditEnabled: () => true,
      isPreviewOnlyWorkbench: () => true,
      rememberPreviewInlineSelection,
      startInlinePreviewEditing,
      syncPreviewToolbarBlockValue,
    }).bindPreviewInteractions(doc);

    paragraph.dispatchEvent(new MouseEvent("click", { bubbles: true, cancelable: true }));

    expect(startInlinePreviewEditing).toHaveBeenCalledWith(
      paragraph,
      expect.objectContaining({
        caretTarget: paragraph,
        placeCaret: false,
      })
    );
    expect(syncPreviewToolbarBlockValue).toHaveBeenLastCalledWith(paragraph, paragraph);
    expect(rememberPreviewInlineSelection).toHaveBeenLastCalledWith(paragraph, paragraph);
    (state as { cleanup?: () => void }).cleanup?.();
  });

  it("syncs toolbar from the current editable text selection", () => {
    const doc = document;
    const state = {};
    doc.body.innerHTML = '<h1 data-preview-source-index="0">标题字</h1><p data-preview-source-index="1">正文段落</p>';
    const paragraph = doc.querySelector("p") as HTMLElement;
    const text = paragraph.firstChild as Text;
    const range = doc.createRange();
    range.setStart(text, 2);
    range.collapse(true);
    const selection = window.getSelection()!;
    selection.removeAllRanges();
    selection.addRange(range);
    const syncPreviewToolbarBlockValue = vi.fn();

    usePreviewInteractionBinder({
      state,
      getInlineEditableSelector: () => "[data-preview-source-index]",
      isInlineEditEnabled: () => true,
      syncPreviewToolbarBlockValue,
    }).bindPreviewInteractions(doc);

    doc.dispatchEvent(new Event("selectionchange"));

    expect(syncPreviewToolbarBlockValue).toHaveBeenCalledWith(paragraph, text);
    (state as { cleanup?: () => void }).cleanup?.();
  });

  it("does not let a stale heading text selection override a later body paragraph click", async () => {
    const doc = document;
    const state = {};
    doc.body.innerHTML = `
      <section data-preview-source-index="0">
        <h1 id="heading">OpenAI</h1>
        <p id="bodyText">正文内容</p>
      </section>
    `;
    const root = doc.querySelector("section") as HTMLElement;
    const heading = doc.getElementById("heading") as HTMLElement;
    const bodyText = doc.getElementById("bodyText") as HTMLElement;
    const range = doc.createRange();
    range.selectNodeContents(heading);
    const selection = window.getSelection()!;
    selection.removeAllRanges();
    selection.addRange(range);

    const rememberPreviewInlineSelection = vi.fn(() => true);
    const startInlinePreviewEditing = vi.fn();
    const syncPreviewToolbarBlockValue = vi.fn();

    usePreviewInteractionBinder({
      state,
      getInlineEditNode: () => root,
      getInteractiveSelector: () => "[data-preview-source-index]",
      getInlineEditableSelector: () => "[data-preview-source-index]",
      isInlineEditEnabled: () => true,
      rememberPreviewInlineSelection,
      startInlinePreviewEditing,
      syncPreviewToolbarBlockValue,
    }).bindPreviewInteractions(doc);

    bodyText.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    await new Promise((resolve) => window.setTimeout(resolve, 0));

    expect(startInlinePreviewEditing).not.toHaveBeenCalled();
    expect(syncPreviewToolbarBlockValue).toHaveBeenLastCalledWith(root, bodyText);
    expect(rememberPreviewInlineSelection).toHaveBeenLastCalledWith(root, bodyText);
    (state as { cleanup?: () => void }).cleanup?.();
  });
});
