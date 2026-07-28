import { afterEach, describe, expect, it } from "vitest";

import { clearPreviewDocumentInteractionState } from "./previewDomState";

describe("previewDomState", () => {
  afterEach(() => {
    document.body.innerHTML = "";
    document.getSelection()?.removeAllRanges();
  });

  it("clears preview interaction classes, editing attributes and native selection", () => {
    const block = document.createElement("section");
    block.className = "is-preview-active is-preview-hover is-preview-inline-editing";
    block.setAttribute("contenteditable", "true");
    block.setAttribute("spellcheck", "false");
    block.textContent = "正文内容";
    document.body.appendChild(block);

    const range = document.createRange();
    range.selectNodeContents(block);
    document.getSelection()?.addRange(range);

    clearPreviewDocumentInteractionState(document);

    expect(block.classList.contains("is-preview-active")).toBe(false);
    expect(block.classList.contains("is-preview-hover")).toBe(false);
    expect(block.classList.contains("is-preview-inline-editing")).toBe(false);
    expect(block.hasAttribute("contenteditable")).toBe(false);
    expect(block.hasAttribute("spellcheck")).toBe(false);
    expect(document.getSelection()?.rangeCount).toBe(0);
  });
});
