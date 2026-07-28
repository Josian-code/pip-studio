import { beforeEach, describe, expect, it } from "vitest";

import {
  childNodeFromPath,
  childNodePathFromRoot,
  createNodeContentsRange,
  createNodeEndRange,
  createPreviewCaretRangeFromPoint,
  firstTextNodeInside,
  getPreviewInlineRange,
  imageCaptionCaretInfo,
  isCaretAtImageCaptionStart,
  placeCaretAtEnd,
  placeCaretAtFirstTextStart,
  placeCaretAtImageCaptionStart,
  previewRangeEndpointSnapshot,
  rangeBelongsToNode,
  restoreRangeEndpoint,
} from "./previewSelectionRange";

function activeRange() {
  const selection = window.getSelection();
  return selection && selection.rangeCount ? selection.getRangeAt(0) : null;
}

describe("previewSelectionRange", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
    window.getSelection()?.removeAllRanges();
  });

  it("places caret at the end of an element and ignores invalid targets", () => {
    const element = document.createElement("p");
    element.innerHTML = "hello <strong>world</strong>";
    document.body.appendChild(element);

    placeCaretAtEnd(element);
    const range = activeRange();

    expect(range?.collapsed).toBe(true);
    expect(range?.startContainer).toBe(element);
    expect(range?.startOffset).toBe(element.childNodes.length);

    placeCaretAtEnd(null);
    expect(activeRange()?.startContainer).toBe(element);
  });

  it("finds the first non-blank descendant text node and places caret at its start", () => {
    const element = document.createElement("section");
    element.innerHTML = "<span>   </span><strong><em>正文</em></strong>";
    document.body.appendChild(element);
    const text = element.querySelector("em")?.firstChild;

    expect(firstTextNodeInside(element)).toBe(text);
    expect(firstTextNodeInside(document.createTextNode("   "))).toBeNull();
    expect(placeCaretAtFirstTextStart(element)).toBe(true);

    const range = activeRange();
    expect(range?.startContainer).toBe(text);
    expect(range?.startOffset).toBe(0);
    expect(placeCaretAtFirstTextStart(document.createElement("hr"))).toBe(false);
  });

  it("resolves image caption caret info and caption start selection", () => {
    const element = document.createElement("p");
    element.innerHTML = '<img src="/a.png" alt=""><span> 图注文字 </span>';
    document.body.appendChild(element);
    const image = element.querySelector("img");
    const span = element.querySelector("span");
    const text = span?.firstChild;

    expect(imageCaptionCaretInfo(element)).toEqual({ image, anchor: span, text });
    expect(placeCaretAtImageCaptionStart(element)).toBe(true);
    expect(activeRange()?.startContainer).toBe(text);
    expect(activeRange()?.startOffset).toBe(0);
    expect(isCaretAtImageCaptionStart(element)).toBe(true);
    expect(imageCaptionCaretInfo(document.createElement("p"))).toBeNull();
  });

  it("places image caption caret after the image when no caption text exists", () => {
    const element = document.createElement("p");
    element.innerHTML = '<img src="/a.png" alt="">';
    document.body.appendChild(element);
    const image = element.querySelector("img") as HTMLImageElement;

    expect(placeCaretAtImageCaptionStart(element)).toBe(true);

    const range = activeRange();
    expect(range?.startContainer).toBe(element);
    expect(range?.startOffset).toBe(Array.from(element.childNodes).indexOf(image) + 1);
    expect(isCaretAtImageCaptionStart(element)).toBe(false);
  });

  it("creates caret ranges from point using browser-specific APIs", () => {
    const text = document.createTextNode("abcdef");
    document.body.appendChild(text);
    const directRange = document.createRange();
    directRange.setStart(text, 2);
    directRange.collapse(true);
    const caretRangeDoc = {
      ...document,
      createRange: document.createRange.bind(document),
      caretRangeFromPoint: () => directRange,
    } as Document & { caretRangeFromPoint: () => Range };

    expect(createPreviewCaretRangeFromPoint(caretRangeDoc, "10", 20)).toBe(directRange);

    const caretPositionDoc = {
      ...document,
      createRange: document.createRange.bind(document),
      caretPositionFromPoint: () => ({ offsetNode: text, offset: 3 }),
    } as unknown as Document & { caretPositionFromPoint: () => { offsetNode: Node; offset: number } };
    const fallbackRange = createPreviewCaretRangeFromPoint(caretPositionDoc, 1, 2);

    expect(fallbackRange?.startContainer).toBe(text);
    expect(fallbackRange?.startOffset).toBe(3);
    expect(createPreviewCaretRangeFromPoint(document, Number.NaN, 2)).toBeNull();
  });

  it("serializes and restores child-node paths with offset clamping", () => {
    const root = document.createElement("div");
    root.innerHTML = "<p>一<span>二三</span></p><p>四</p>";
    const spanText = root.querySelector("span")?.firstChild as Text;

    expect(childNodePathFromRoot(root, spanText)).toEqual([0, 1, 0]);
    expect(childNodeFromPath(root, [0, 1, 0])).toBe(spanText);
    expect(childNodePathFromRoot(root, document.createTextNode("outside"))).toBeNull();
    expect(childNodeFromPath(root, [9])).toBeNull();

    const snapshot = previewRangeEndpointSnapshot(root, spanText, -2);
    expect(snapshot).toEqual({ path: [0, 1, 0], offset: 0 });
    expect(restoreRangeEndpoint(root, { path: [0, 1, 0], offset: 9 })).toEqual({
      node: spanText,
      offset: 2,
    });
    expect(restoreRangeEndpoint(root, null)).toEqual({ node: root, offset: 0 });
  });

  it("detects whether selected ranges belong to a preview node", () => {
    const host = document.createElement("section");
    host.innerHTML = "<p>内部</p>";
    const outside = document.createElement("p");
    outside.textContent = "外部";
    document.body.append(host, outside);
    const insideText = host.querySelector("p")?.firstChild as Text;
    const outsideText = outside.firstChild as Text;

    const range = document.createRange();
    range.setStart(insideText, 0);
    range.setEnd(insideText, 2);
    window.getSelection()?.addRange(range);

    const cloned = getPreviewInlineRange(host);
    expect(cloned).not.toBe(range);
    expect(cloned?.toString()).toBe("内部");
    expect(rangeBelongsToNode(range, host)).toBe(true);

    window.getSelection()?.removeAllRanges();
    const outsideRange = document.createRange();
    outsideRange.setStart(outsideText, 0);
    outsideRange.setEnd(outsideText, 2);
    window.getSelection()?.addRange(outsideRange);

    expect(getPreviewInlineRange(host)).toBeNull();
    expect(rangeBelongsToNode(outsideRange, host)).toBe(false);
  });

  it("creates full-content and collapsed-end ranges for element nodes", () => {
    const element = document.createElement("p");
    element.innerHTML = "a<span>b</span>";

    const contentsRange = createNodeContentsRange(element);
    const endRange = createNodeEndRange(element);

    expect(contentsRange?.startContainer).toBe(element);
    expect(contentsRange?.startOffset).toBe(0);
    expect(contentsRange?.endOffset).toBe(element.childNodes.length);
    expect(endRange?.collapsed).toBe(true);
    expect(endRange?.startContainer).toBe(element);
    expect(endRange?.startOffset).toBe(element.childNodes.length);
    expect(createNodeContentsRange(document.createTextNode("text"))).toBeNull();
    expect(createNodeEndRange(null)).toBeNull();
  });
});
