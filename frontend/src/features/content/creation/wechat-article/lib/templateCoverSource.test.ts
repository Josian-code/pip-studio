import { describe, expect, it } from "vitest";

import {
  htmlSourceWithTemplateCoverHidden,
  htmlSourceWithTemplateCoverSubtitle,
  isGeneratedTemplateCoverPreviewNode,
} from "./templateCoverSource";

describe("templateCoverSource", () => {
  it("detects generated template cover preview nodes", () => {
    const title = document.createElement("h1");
    title.setAttribute("data-preview-target", "title");
    expect(isGeneratedTemplateCoverPreviewNode(title)).toBe(true);

    const coverAsset = document.createElement("section");
    coverAsset.setAttribute("data-template-asset-id", "hero:cover");
    expect(isGeneratedTemplateCoverPreviewNode(coverAsset)).toBe(true);

    const normalAsset = document.createElement("section");
    normalAsset.setAttribute("data-template-asset-id", "hero:body");
    expect(isGeneratedTemplateCoverPreviewNode(normalAsset)).toBe(false);
    expect(isGeneratedTemplateCoverPreviewNode(document.createTextNode("text"))).toBe(false);
  });

  it("inserts a hidden cover marker and removes the targeted h1 title", () => {
    expect(htmlSourceWithTemplateCoverHidden("<h1>标题</h1><p>正文</p>", 0)).toBe(
      '<p data-template-cover-hidden="1" style="display:none;"></p><p>正文</p>'
    );
  });

  it("keeps non-title target blocks and existing marker coercion semantics", () => {
    expect(htmlSourceWithTemplateCoverHidden("<h1>标题</h1><p>正文</p>", 1)).toBe(
      '<p data-template-cover-hidden="1" style="display:none;"></p><h1>标题</h1><p>正文</p>'
    );

    expect(
      htmlSourceWithTemplateCoverHidden(
        '<p data-template-cover-hidden="1" style="display:none;"></p><h1>标题</h1>',
        null
      )
    ).toBe('<p data-template-cover-hidden="1" style="display:none;"></p>');
  });

  it("inserts and updates hidden cover subtitle metadata", () => {
    expect(htmlSourceWithTemplateCoverSubtitle("<p>正文</p>", " 副标题 ")).toBe(
      '<p data-template-cover-meta="1" style="display:none;" data-template-cover-subtitle="副标题"></p><p>正文</p>'
    );

    expect(
      htmlSourceWithTemplateCoverSubtitle(
        '<p data-template-cover-meta="1" style="display:none;" data-template-cover-subtitle="旧"></p><p>正文</p>',
        "新"
      )
    ).toBe('<p data-template-cover-meta="1" style="display:none;" data-template-cover-subtitle="新"></p><p>正文</p>');
  });
});
