import { describe, expect, it } from "vitest";

import { closestTemplateAssetPreviewNode } from "./templateAssetPreviewNode";

function buildNestedRoot(attrs: Record<string, string>) {
  const root = document.createElement("section");
  Object.entries(attrs).forEach(([name, value]) => root.setAttribute(name, value));
  const child = document.createElement("span");
  root.appendChild(child);
  return { child, root };
}

describe("templateAssetPreviewNode", () => {
  it("finds template asset source-index roots first", () => {
    const { child, root } = buildNestedRoot({
      "data-ww-source": "template-asset",
      "data-preview-source-index": "2",
    });

    expect(closestTemplateAssetPreviewNode(child)).toBe(root);
  });

  it("finds template asset id source-index roots", () => {
    const { child, root } = buildNestedRoot({
      "data-template-asset-id": "asset-1",
      "data-preview-source-index": "2",
    });

    expect(closestTemplateAssetPreviewNode(child)).toBe(root);
  });

  it("falls back to block-index roots", () => {
    const { child, root } = buildNestedRoot({
      "data-template-asset-id": "asset-2",
      "data-preview-block-index": "4",
    });

    expect(closestTemplateAssetPreviewNode(child)).toBe(root);
  });

  it("falls back to title target roots", () => {
    const { child, root } = buildNestedRoot({
      "data-ww-source": "template-asset",
      "data-preview-target": "title",
    });

    expect(closestTemplateAssetPreviewNode(child)).toBe(root);
  });

  it("falls back to template component roots without preview indexes", () => {
    const { child, root } = buildNestedRoot({
      "data-ww-source": "template-asset",
      "data-template-component-root": "1",
      "data-template-asset-id": "system-heading",
    });

    expect(closestTemplateAssetPreviewNode(child)).toBe(root);
    expect(closestTemplateAssetPreviewNode(root)).toBe(root);
  });

  it("keeps source-index precedence over block-index and title matches", () => {
    const sourceRoot = document.createElement("section");
    sourceRoot.setAttribute("data-template-asset-id", "source");
    sourceRoot.setAttribute("data-preview-source-index", "1");
    const blockRoot = document.createElement("div");
    blockRoot.setAttribute("data-template-asset-id", "block");
    blockRoot.setAttribute("data-preview-block-index", "2");
    const titleRoot = document.createElement("p");
    titleRoot.setAttribute("data-template-asset-id", "title");
    titleRoot.setAttribute("data-preview-target", "title");
    const child = document.createElement("span");
    sourceRoot.appendChild(blockRoot);
    blockRoot.appendChild(titleRoot);
    titleRoot.appendChild(child);

    expect(closestTemplateAssetPreviewNode(child)).toBe(sourceRoot);
  });

  it("returns null when input is not a matching element", () => {
    expect(closestTemplateAssetPreviewNode(null)).toBeNull();
    expect(closestTemplateAssetPreviewNode(document.createTextNode("text"))).toBeNull();
    expect(closestTemplateAssetPreviewNode(document.createElement("section"))).toBeNull();
  });
});
