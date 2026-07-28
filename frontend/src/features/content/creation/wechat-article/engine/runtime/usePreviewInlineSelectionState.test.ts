import { beforeEach, describe, expect, it } from "vitest";

import { usePreviewInlineSelectionState } from "./usePreviewInlineSelectionState";

describe("usePreviewInlineSelectionState", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
    document.getSelection()?.removeAllRanges();
  });

  it("syncs toolbar block type and font size from the clicked text inside the same editable root", () => {
    document.body.innerHTML = `
      <select data-preview-command="heading">
        <option value="paragraph">正文</option>
        <option value="h1">H1</option>
      </select>
      <select data-preview-command="font-size">
        <option value="16px">16px</option>
      </select>
      <section data-preview-source-index="0">
        <h1><span id="headingText" style="font-size: 30px;">标题字</span></h1>
        <p><span id="bodyText" style="font-size: 16px;">正文内容</span></p>
      </section>
    `;
    const root = document.querySelector("section") as HTMLElement;
    const headingText = document.getElementById("headingText") as HTMLElement;
    const bodyText = document.getElementById("bodyText") as HTMLElement;
    const blockSelect = document.querySelector("[data-preview-command='heading']") as HTMLSelectElement;
    const fontSizeSelect = document.querySelector("[data-preview-command='font-size']") as HTMLSelectElement;
    const blockValue = { value: "" };
    const fontSizeValue = { value: "" };

    const { syncPreviewToolbarBlockValue } = usePreviewInlineSelectionState({
      state: { node: root },
      toolbarBlockValue: blockValue,
      toolbarFontSizeValue: fontSizeValue,
      getHeadingTags: () => ["h1", "h2", "h3", "h4", "h5", "h6", "h7"],
    });

    syncPreviewToolbarBlockValue(root, headingText);
    expect(blockValue.value).toBe("h1");
    expect(fontSizeValue.value).toBe("30px");
    expect(blockSelect.value).toBe("h1");
    expect(fontSizeSelect.value).toBe("30px");

    syncPreviewToolbarBlockValue(root, bodyText);
    expect(blockValue.value).toBe("paragraph");
    expect(fontSizeValue.value).toBe("16px");
    expect(blockSelect.value).toBe("paragraph");
    expect(fontSizeSelect.value).toBe("16px");
  });

  it("falls back to the current selection when a direct target is not provided", () => {
    document.body.innerHTML = `
      <section data-preview-source-index="0">
        <h1><span id="headingText" style="font-size: 30px;">标题字</span></h1>
        <p><span id="bodyText" style="font-size: 16px;">正文内容</span></p>
      </section>
    `;
    const root = document.querySelector("section") as HTMLElement;
    const bodyText = document.getElementById("bodyText") as HTMLElement;
    const range = document.createRange();
    range.setStart(bodyText.firstChild as Text, 0);
    range.setEnd(bodyText.firstChild as Text, 2);
    document.getSelection()?.removeAllRanges();
    document.getSelection()?.addRange(range);

    const blockValue = { value: "h1" };
    const fontSizeValue = { value: "30px" };
    const { syncPreviewToolbarBlockValue } = usePreviewInlineSelectionState({
      state: { node: root },
      toolbarBlockValue: blockValue,
      toolbarFontSizeValue: fontSizeValue,
      getHeadingTags: () => ["h1", "h2", "h3", "h4", "h5", "h6", "h7"],
    });

    syncPreviewToolbarBlockValue(root);

    expect(blockValue.value).toBe("paragraph");
    expect(fontSizeValue.value).toBe("16px");
  });
});
