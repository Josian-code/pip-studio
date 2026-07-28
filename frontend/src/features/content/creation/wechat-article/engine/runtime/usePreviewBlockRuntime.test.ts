import { beforeEach, describe, expect, it, vi } from "vitest";

import { usePreviewBlockFormattingActions } from "./usePreviewBlockRuntime";

describe("usePreviewBlockFormattingActions", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
    document.getSelection()?.removeAllRanges();
  });

  it("keeps the remaining body block active after splitting selected text into an H1 block", () => {
    document.body.innerHTML = '<p data-preview-source-index="0">第一段文字，后续仍然是正文</p>';
    const paragraph = document.querySelector("p") as HTMLElement;
    const text = paragraph.firstChild as Text;
    const range = document.createRange();
    range.setStart(text, 0);
    range.setEnd(text, 5);
    document.getSelection()?.removeAllRanges();
    document.getSelection()?.addRange(range);

    const stream = {
      contentFormat: "html",
      markdown: "<p>第一段文字，后续仍然是正文</p>",
    };
    const setSplitActivePreviewBlock = vi.fn();
    const clearInlinePreviewEditing = vi.fn();

    const { splitSelectionIntoBlock } = usePreviewBlockFormattingActions({
      stream,
      getInlineEditNode: () => paragraph,
      getHeadingTags: () => ["h1", "h2", "h3", "h4", "h5", "h6", "h7"],
      previewSourceBlockHtml: (tagName, html) => `<${tagName}>${html}</${tagName}>`,
      setSplitActivePreviewBlock,
      clearInlinePreviewEditing,
    });

    expect(splitSelectionIntoBlock("h1")).toBe(true);
    expect(stream.markdown).toBe("<h1>第一段文字</h1><p>，后续仍然是正文</p>");
    expect(setSplitActivePreviewBlock).toHaveBeenCalledWith(1);
    expect(clearInlinePreviewEditing).toHaveBeenCalled();
  });
});
