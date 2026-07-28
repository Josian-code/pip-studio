import { beforeEach, describe, expect, it, vi } from "vitest";

import { usePreviewInlineEditingActions } from "./usePreviewInlineEditingActions";

describe("usePreviewInlineEditingActions", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it("enables inline editing in preserve mode without collapsing the native text selection", () => {
    document.body.innerHTML = '<p data-preview-source-index="0">这是一段正文内容</p>';
    const paragraph = document.querySelector("p") as HTMLElement;
    const text = paragraph.firstChild as Text;
    const range = document.createRange();
    range.setStart(text, 0);
    range.setEnd(text, 4);
    const selection = window.getSelection()!;
    selection.removeAllRanges();
    selection.addRange(range);

    const setSavedRange = vi.fn();
    const focusPreviewEditableNode = vi.fn(() => true);
    const rememberPreviewInlineSelection = vi.fn(() => true);
    const syncPreviewToolbarBlockValue = vi.fn();
    const state: { node?: Element | null } = {};

    usePreviewInlineEditingActions({
      state,
      toolbarInteraction: { setSavedRange },
      isInlineEditEnabled: () => true,
      focusPreviewEditableNode,
      rememberPreviewInlineSelection,
      syncPreviewToolbarBlockValue,
    }).startInlinePreviewEditing(paragraph, {
      placeCaret: false,
      preserveSelection: true,
    });

    expect(state.node).toBe(paragraph);
    expect(paragraph.getAttribute("contenteditable")).toBe("true");
    expect(paragraph.classList.contains("is-preview-inline-editing")).toBe(true);
    expect(syncPreviewToolbarBlockValue).toHaveBeenCalledWith(paragraph, paragraph);
    expect(focusPreviewEditableNode).not.toHaveBeenCalled();
    expect(rememberPreviewInlineSelection).toHaveBeenCalledWith(paragraph, paragraph);
    expect(setSavedRange).toHaveBeenCalled();
    expect(selection.toString()).toBe("这是一段");
  });

  it("resets iframe toolbar selects when inline editing is cleared", () => {
    document.body.innerHTML = `
      <select data-preview-command="heading">
        <option value="paragraph">正文</option>
        <option value="h1">H1</option>
      </select>
      <select data-preview-command="font-size">
        <option value="16px">16px</option>
        <option value="30px">30px</option>
      </select>
      <p data-preview-source-index="0" contenteditable="true" class="is-preview-inline-editing">正文内容</p>
    `;
    const paragraph = document.querySelector("p") as HTMLElement;
    const blockSelect = document.querySelector("[data-preview-command='heading']") as HTMLSelectElement;
    const fontSizeSelect = document.querySelector("[data-preview-command='font-size']") as HTMLSelectElement;
    blockSelect.value = "h1";
    fontSizeSelect.value = "30px";
    const toolbarBlockValue = { value: "h1" };
    const toolbarFontSizeValue = { value: "30px" };
    const state = {
      node: paragraph,
      originalHtml: paragraph.innerHTML,
      originalOuterHtml: paragraph.outerHTML,
    };

    usePreviewInlineEditingActions({
      state,
      toolbarBlockValue,
      toolbarFontSizeValue,
    }).clearInlinePreviewEditing();

    expect(toolbarBlockValue.value).toBe("paragraph");
    expect(toolbarFontSizeValue.value).toBe("16px");
    expect(blockSelect.value).toBe("paragraph");
    expect(fontSizeSelect.value).toBe("16px");
  });
});
