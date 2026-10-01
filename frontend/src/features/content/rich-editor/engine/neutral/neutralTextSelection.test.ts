import { describe, expect, it } from "vitest";
import { TextSelection } from "@tiptap/pm/state";
import { getSchema } from "@tiptap/core";
import { createNeutralRichExtensions } from "./neutralRichText";
import { neutralTextSelection } from "./neutralTextSelection";

const schema = getSchema(createNeutralRichExtensions());

describe("neutralTextSelection", () => {
  it("uses doc/content indices and UTF-16 offsets for a single text node", () => {
    const doc = schema.nodeFromJSON({
      type: "doc", content: [{ type: "paragraph", content: [{ type: "text", text: "A😀BC" }] }],
    });
    expect(neutralTextSelection(doc, TextSelection.create(doc, 2, 4))).toEqual({
      path: [0, 0], startOffset: 1, endOffset: 3, selectedText: "😀",
    });
    expect(neutralTextSelection(doc, TextSelection.create(doc, 3, 4))).toBeNull();
  });

  it("locates nested text without flattening its parent structure", () => {
    const doc = schema.nodeFromJSON({
      type: "doc", content: [{
        type: "blockquote", content: [{
          type: "paragraph", content: [{ type: "text", text: "xyz" }],
        }],
      }],
    });
    expect(neutralTextSelection(doc, TextSelection.create(doc, 3, 4))).toEqual({
      path: [0, 0, 0], startOffset: 1, endOffset: 2, selectedText: "y",
    });
  });

  it("captures a same-paragraph range across different marks without inventing a single text path", () => {
    const doc = schema.nodeFromJSON({
      type: "doc", content: [{ type: "paragraph", content: [
        { type: "text", text: "plain" },
        { type: "text", text: "bold", marks: [{ type: "bold" }] },
      ] }],
    });
    expect(neutralTextSelection(doc, TextSelection.create(doc, 4, 8))).toEqual({
      selectionVersion: 2, range: { blockPath: [0], startChildIndex: 0, startOffset: 3,
        endChildIndex: 1, endOffset: 2 }, selectedText: "inbo",
    });
  });

  it("rejects a cross-paragraph range and a range containing a hard break", () => {
    const doc = schema.nodeFromJSON({ type: "doc", content: [
      { type: "paragraph", content: [{ type: "text", text: "one" }] },
      { type: "paragraph", content: [{ type: "text", text: "two" }] },
    ] });
    expect(neutralTextSelection(doc, TextSelection.create(doc, 2, 7))).toBeNull();
    const broken = schema.nodeFromJSON({ type: "doc", content: [{ type: "paragraph", content: [
      { type: "text", text: "a" }, { type: "hardBreak" }, { type: "text", text: "b" },
    ] }] });
    expect(neutralTextSelection(broken, TextSelection.create(broken, 1, 4))).toBeNull();
  });

  it("keeps UTF-16 surrogate checks across marked text nodes", () => {
    const doc = schema.nodeFromJSON({ type: "doc", content: [{ type: "paragraph", content: [
      { type: "text", text: "A😀" }, { type: "text", text: "中文", marks: [{ type: "bold" }] },
    ] }] });
    expect(neutralTextSelection(doc, TextSelection.create(doc, 2, 5))).toEqual({
      selectionVersion: 2, range: { blockPath: [0], startChildIndex: 0, startOffset: 1,
        endChildIndex: 1, endOffset: 1 }, selectedText: "😀中",
    });
    expect(neutralTextSelection(doc, TextSelection.create(doc, 3, 5))).toBeNull();
  });
});
