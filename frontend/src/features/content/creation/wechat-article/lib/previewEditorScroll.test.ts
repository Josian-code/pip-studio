import { describe, expect, it } from "vitest";

import {
  isStreamEditorLogicalBlock,
  streamEditorLogicalBlocks,
  streamEditorScrollMetrics,
  streamEditorViewportBlockMetrics,
} from "./previewEditorScroll";

function setRect(element: Element, rect: Partial<DOMRect>): void {
  element.getBoundingClientRect = () =>
    ({
      top: 0,
      bottom: 0,
      left: 0,
      right: 0,
      width: 0,
      height: 0,
      x: 0,
      y: 0,
      toJSON: () => ({}),
      ...rect,
    }) as DOMRect;
}

function setScrollMetrics(
  element: Element,
  values: { clientHeight: number; scrollHeight: number; scrollTop: number }
): void {
  Object.defineProperty(element, "clientHeight", { configurable: true, value: values.clientHeight });
  Object.defineProperty(element, "scrollHeight", { configurable: true, value: values.scrollHeight });
  Object.defineProperty(element, "scrollTop", { configurable: true, value: values.scrollTop });
}

describe("previewEditorScroll", () => {
  it("identifies logical blocks with existing tag and option rules", () => {
    const paragraph = document.createElement("p");
    const emptyList = document.createElement("ul");
    const list = document.createElement("ul");
    list.innerHTML = "<li>item</li>";
    const emptyTable = document.createElement("table");
    const table = document.createElement("table");
    table.innerHTML = "<tr><td>cell</td></tr>";
    const heading7 = document.createElement("h7");
    const custom = document.createElement("aside");

    expect(isStreamEditorLogicalBlock(paragraph)).toBe(true);
    expect(isStreamEditorLogicalBlock(emptyList)).toBe(false);
    expect(isStreamEditorLogicalBlock(list)).toBe(true);
    expect(isStreamEditorLogicalBlock(emptyTable)).toBe(false);
    expect(isStreamEditorLogicalBlock(table)).toBe(true);
    expect(isStreamEditorLogicalBlock(heading7)).toBe(false);
    expect(isStreamEditorLogicalBlock(heading7, { headingTags: ["h7"] })).toBe(true);
    expect(isStreamEditorLogicalBlock(custom, { inlineBlockTags: ["aside"] })).toBe(true);
    expect(isStreamEditorLogicalBlock(custom, { isTemplateAssetSourceElement: () => true })).toBe(true);
    expect(isStreamEditorLogicalBlock(null)).toBe(false);
  });

  it("finds top-level logical blocks from supported editor roots", () => {
    const host = document.createElement("section");
    host.innerHTML = `
      <div class="article-preview-editor-prose">
        <section data-template-asset-id="asset-1"><p>nested</p></section>
        <p>standalone</p>
        <ul><li>list</li></ul>
        <ul></ul>
      </div>
    `;

    const blocks = streamEditorLogicalBlocks(host, {
      isTemplateAssetSourceElement: (node) => (node as Element).hasAttribute?.("data-template-asset-id") || false,
    });

    expect(blocks.map((node) => node.tagName.toLowerCase())).toEqual(["section", "p", "ul"]);
    expect(blocks[0]?.getAttribute("data-template-asset-id")).toBe("asset-1");
  });

  it("computes viewport block index and progress from block rects", () => {
    const host = document.createElement("section");
    host.innerHTML = '<div class="article-preview-editor-prose"><p>one</p><p>two</p><p>three</p></div>';
    setRect(host, { top: 100, bottom: 500, height: 400 });
    const [first, second, third] = Array.from(host.querySelectorAll("p"));
    if (!first || !second || !third) {
      throw new Error("测试初始化失败：缺少滚动段落节点");
    }
    setRect(first, { top: 90, bottom: 120, height: 30 });
    setRect(second, { top: 120, bottom: 170, height: 50 });
    setRect(third, { top: 170, bottom: 230, height: 60 });

    expect(streamEditorViewportBlockMetrics(host)).toEqual({ index: 1, progress: 0.08 });
  });

  it("combines scroll metrics with fallback or computed block metrics", () => {
    const host = document.createElement("section");
    host.innerHTML = '<div class="article-preview-editor-prose"><p>one</p></div>';
    setScrollMetrics(host, { clientHeight: 100, scrollHeight: 500, scrollTop: 50 });
    setRect(host, { top: 0, bottom: 100, height: 100 });
    setRect(host.querySelector("p") as Element, { top: 0, bottom: 100, height: 100 });

    expect(streamEditorScrollMetrics(null, { blockIndex: 2, blockProgress: 0.5 })).toEqual({
      blockIndex: 2,
      blockProgress: 0.5,
    });
    expect(streamEditorScrollMetrics(null)).toBeNull();
    expect(streamEditorScrollMetrics(host, { blockIndex: "3", blockProgress: "0.25" })).toEqual({
      top: 50,
      clientHeight: 100,
      scrollHeight: 500,
      maxScrollTop: 400,
      ratio: 0.125,
      blockIndex: 3,
      blockProgress: 0.25,
    });
    expect(streamEditorScrollMetrics(host, { blockIndex: "nope", blockProgress: "0.25" })).toMatchObject({
      blockIndex: 0,
      blockProgress: 0.24,
    });
  });
});
