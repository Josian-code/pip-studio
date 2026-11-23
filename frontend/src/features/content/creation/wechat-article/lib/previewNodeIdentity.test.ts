import { describe, expect, it } from "vitest";

import { applyPreviewActiveClass } from "@/features/content/rich-editor";
import { previewNodeBlockCount, previewNodeIndex, previewNodeKey } from "./previewNodeIdentity";

function elementWithAttrs(attrs: Record<string, string>) {
  const element = document.createElement("section");
  Object.entries(attrs).forEach(([name, value]) => element.setAttribute(name, value));
  return element;
}

describe("previewNodeIdentity", () => {
  it("resolves preview node index with existing source coercion before block index", () => {
    expect(
      previewNodeIndex(
        elementWithAttrs({
          "data-preview-source-index": "3",
          "data-preview-block-index": "7",
        })
      )
    ).toBe(3);
    expect(previewNodeIndex(elementWithAttrs({ "data-preview-block-index": "7" }))).toBe(0);
    expect(
      previewNodeIndex({
        getAttribute: (name) => (name === "data-preview-block-index" ? "7" : undefined),
      })
    ).toBe(7);
    expect(previewNodeIndex(elementWithAttrs({ "data-preview-source-index": "" }))).toBe(0);
    expect(previewNodeIndex(elementWithAttrs({}))).toBe(0);
    expect(previewNodeIndex(null)).toBeNull();
  });

  it("resolves preview node block count with existing positive fallback rules", () => {
    expect(
      previewNodeBlockCount(
        elementWithAttrs({
          "data-preview-source-count": "4",
          "data-preview-block-count": "2",
        })
      )
    ).toBe(4);
    expect(previewNodeBlockCount(elementWithAttrs({ "data-preview-block-count": "2" }))).toBe(2);
    expect(previewNodeBlockCount(elementWithAttrs({ "data-preview-source-count": "0" }))).toBe(1);
    expect(previewNodeBlockCount(elementWithAttrs({ "data-preview-block-count": "-1" }))).toBe(1);
    expect(previewNodeBlockCount(elementWithAttrs({}))).toBe(1);
  });

  it("keeps generated cover key precedence and fallback", () => {
    const cover = elementWithAttrs({ "data-template-asset-id": "hero:cover" });
    const titleCover = elementWithAttrs({});

    expect(previewNodeKey(cover, { isGeneratedCover: () => true })).toBe("cover:hero:cover");
    expect(previewNodeKey(titleCover, { isGeneratedCover: () => true })).toBe("cover:title");
  });

  it("uses closest template asset root before current node attributes", () => {
    const root = elementWithAttrs({ "data-template-asset-id": "asset-root" });
    const child = elementWithAttrs({ "data-preview-target": "title" });
    root.appendChild(child);

    expect(
      previewNodeKey(child, {
        closestTemplateAssetNode: () => root,
      })
    ).toBe("asset:asset-root");
  });

  it("selects the second use of a paragraph template below an H3", () => {
    const doc = document.implementation.createHTMLDocument();
    doc.body.innerHTML = `<p data-template-asset-id="para" data-preview-source-index="2">同一段正文</p>
      <h3 data-preview-source-index="3">中标题</h3>
      <p data-template-asset-id="para" data-preview-source-index="4">同一段正文</p>`;
    const target = doc.body.lastElementChild!;
    applyPreviewActiveClass(doc, { activeNodeKey: previewNodeKey(target), nodeKey: previewNodeKey, pointerActive: true });
    expect(Array.from(doc.querySelectorAll(".is-preview-active"))).toEqual([target]);
  });

  it("keeps key fallback order for asset, target, source and block attributes", () => {
    expect(previewNodeKey(elementWithAttrs({ "data-template-asset-id": "asset-1" }))).toBe("asset:asset-1");
    expect(previewNodeKey(elementWithAttrs({ "data-preview-target": "title" }))).toBe("target:title");
    expect(previewNodeKey(elementWithAttrs({ "data-preview-source-index": "2" }))).toBe("source:2");
    expect(previewNodeKey(elementWithAttrs({ "data-preview-block-index": "5" }))).toBe("block:5");
    expect(previewNodeKey(elementWithAttrs({}))).toBe("");
  });

  it("returns empty key for non-element nodes", () => {
    expect(previewNodeKey(null)).toBe("");
    expect(previewNodeKey(document.createTextNode("text"))).toBe("");
  });
});
