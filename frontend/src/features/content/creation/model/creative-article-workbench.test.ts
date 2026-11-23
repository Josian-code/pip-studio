// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { workbenchImageTarget, workbenchTextSelection } from "./creative-article-workbench";
import { readWorkbenchDocument } from "../lib/workbench-document-bridge";
import type { ContentDocument } from "../api/content-revision.api";

const value: ContentDocument = { schemaVersion: 3, contentType: "article", presentationSubtype: "richArticle",
  title: "", summary: "", markdown: "", media: [], richText: { type: "doc", content: [
    { type: "paragraph", content: [{ type: "text", text: "重复文字" }] },
    { type: "paragraph", content: [{ type: "text", text: "重复", marks: [{ type: "bold" }] }, { type: "text", text: "文字" }] },
  ] } };
describe("原工作台选区交接", () => {
  it("以块索引选中第二段重复文字，并保留跨格式范围", () => {
    expect(workbenchTextSelection(value, "<p>重复文字</p><p><strong>重复</strong>文字</p>", 1, 1, 4))
      .toEqual({ selectionVersion: 2, range: { blockPath: [1], startChildIndex: 0, startOffset: 1,
        endChildIndex: 1, endOffset: 2 }, selectedText: "复文字" });
  });
  it("拒绝变化后的 HTML 和越界范围", () => {
    expect(workbenchTextSelection(value, "<p>正文变了</p>", 0, 0, 4)).toBeNull();
    expect(workbenchTextSelection(value, "<p>重复文字</p>", 0, 1, 9)).toBeNull();
  });
  it("保留原文，在段首、中间、末尾的真实光标位置插入", () => {
    for (const point of [0, 2, 4]) {
      expect(workbenchTextSelection(value, "<p>重复文字</p><p>重复文字</p>", 0, point, point, true))
        .toEqual({ path: [0, 0], startOffset: point, endOffset: point, selectedText: "" });
    }
    expect(workbenchTextSelection(value, "<p>重复文字</p><p>重复文字</p>", 1, 0, 0, true))
      .toEqual({ path: [1, 0], startOffset: 0, endOffset: 0, selectedText: "" });
    expect(workbenchTextSelection(value, "<p>不同文字</p><p>重复文字</p>", 0, 2, 2, true)).toBeNull();
  });
  it("空白稿有可恢复的段落锚点，替换仍不接受空范围", () => {
    const blank = { ...value, richText: { type: "doc" as const, content: [{ type: "paragraph" }] } };
    expect(workbenchTextSelection(blank, "<p><br></p>", 0, 0, 0, true)).toEqual({ selectionVersion: 2,
      range: { blockPath: [0], startChildIndex: 0, startOffset: 0, endChildIndex: 0, endOffset: 0 }, selectedText: "" });
    expect(workbenchTextSelection(blank, "<p><br></p>", 0, 0, 0)).toBeNull();
  });
});

describe("原工作台图片定位", () => {
  const urls = new Map([["101", "blob:http://localhost/original-image"]]);
  const original = { ...value, media: [{ assetId: "101", role: "inline" as const,
    image: { schemaVersion: 1 as const, contentType: "image/png" as const,
      sizeBytes: 20, width: 800, height: 600, checksum: "a".repeat(64) } }] };
  it("同一张图重复出现时只替换选中的第二处", () => {
    const document = readWorkbenchDocument('<p><img src="blob:http://localhost/original-image"></p><p>正文</p><p><img src="blob:http://localhost/original-image"></p>', original, urls);
    expect(workbenchImageTarget(document, urls, { purpose: "replace", sourceUrl: urls.get("101")!, blockIndex: 2 }))
      .toEqual({ operation: "replaceInline", role: "inline", nodePath: [2], sourceAssetId: "101" });
    expect(() => workbenchImageTarget(document, urls, { purpose: "replace", sourceUrl: urls.get("101")! }))
      .toThrow("无法确定原图片位置");
  });
  it("嵌套段落之后的插图定位到所属组件，不把逻辑段落数当根节点数", () => {
    const document = readWorkbenchDocument('<section><p>第一段</p><p>第二段</p></section><p>末段</p>', { ...value, media: [] });
    expect(workbenchImageTarget(document, urls, { purpose: "insert", blockIndex: 1 }))
      .toEqual({ operation: "insertInline", role: "inline", afterBlockIndex: 0 });
    expect(workbenchImageTarget(document, urls, { purpose: "insert" }))
      .toEqual({ operation: "insertInline", role: "inline", afterBlockIndex: 1 });
    expect(() => workbenchImageTarget(document, urls, { purpose: "insert", blockIndex: 8 })).toThrow("位置已改变");
  });
});
