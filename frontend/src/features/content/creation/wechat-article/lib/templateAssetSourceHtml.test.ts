import { describe, expect, it } from "vitest";

import { tagTemplateAssetSourceHtml } from "./templateAssetSourceHtml";

describe("templateAssetSourceHtml", () => {
  it("tags a single template asset root and stabilizes heading/body styles", () => {
    expect(
      tagTemplateAssetSourceHtml(
        '<section><h2 data-template-asset-id="child">标题</h2><p>正文</p></section>',
        "asset-1"
      )
    ).toBe(
      '<section data-ww-source="template-asset" data-template-component-origin="template" data-template-component-root="1" data-template-asset-id="asset-1"><h2 style="color: inherit; border-left: 0px; padding-left: 0px; border-bottom: 0px;">标题</h2><p style="color: inherit;">正文</p></section>'
    );
  });

  it("keeps system template asset inline styles untouched", () => {
    expect(tagTemplateAssetSourceHtml("<section><h2>标题</h2><p>正文</p></section>", "asset-1", "system")).toBe(
      '<section data-ww-source="template-asset" data-template-component-origin="system" data-template-component-root="1" data-template-asset-id="asset-1"><h2>标题</h2><p>正文</p></section>'
    );
  });

  it("wraps multiple meaningful nodes with existing descendant annotation behavior", () => {
    expect(
      tagTemplateAssetSourceHtml(
        '<h2 data-ww-source="template-asset" data-template-component-root="1">标题</h2><p data-template-asset-id="old">正文</p>',
        "asset-2"
      )
    ).toBe(
      '<section data-ww-source="template-asset" data-template-component-origin="template" data-template-component-root="1" data-template-asset-id="asset-2" data-template-component-wrapper="1" style="display:block;margin:0;padding:0;border:0;background:transparent;"><h2 data-ww-source="template-asset" data-template-component-root="1" style="color: inherit; border-left: 0px; padding-left: 0px; border-bottom: 0px;">标题</h2><p data-template-asset-id="old" style="color: inherit;">正文</p></section>'
    );
  });

  it("preserves empty html and falls back when DOMParser is unavailable", () => {
    expect(tagTemplateAssetSourceHtml("  ")).toBe("");

    const originalParser = globalThis.DOMParser;
    Object.defineProperty(globalThis, "DOMParser", {
      configurable: true,
      value: undefined,
    });
    try {
      expect(tagTemplateAssetSourceHtml("<p>正文</p>")).toBe("<p>正文</p>");
      expect(tagTemplateAssetSourceHtml(null)).toBe("");
    } finally {
      Object.defineProperty(globalThis, "DOMParser", {
        configurable: true,
        value: originalParser,
      });
    }
  });
});
