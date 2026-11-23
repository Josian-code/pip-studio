import { describe, expect, it } from "vitest";
import { generatedInlineImageSourceHtml } from "../wechat-article/lib/previewImages";
import { hydrateTemplateComponentWithText } from "../wechat-article/lib/templateComponentMatching";
import { tagTemplateAssetSourceHtml } from "../wechat-article/lib/templateAssetSourceHtml";
import { replaceHtmlSourceBlocksAtIndex } from "../wechat-article/lib/htmlSourceEditing";
import { buildDisplayTemplateAssetPack } from "@/features/material/assets";
import type { ContentDocument, ContentMediaRef } from "../api/content-revision.api";
import { readWorkbenchDocument, renderWorkbenchDocument, type WorkbenchDocument } from "./workbench-document-bridge";

const evidence = { schemaVersion: 1 as const, contentType: "image/png" as const,
  sizeBytes: 20, width: 800, height: 600, checksum: "a".repeat(64) };
const inline: ContentMediaRef = { assetId: "101", role: "inline", image: evidence };
const cover: ContentMediaRef = { assetId: "102", role: "cover", image: { ...evidence, checksum: "b".repeat(64) } };
const images = new Map([["101", "blob:http://localhost/original-image"], ["102", "blob:http://localhost/cover"]]);
function document(): WorkbenchDocument {
  return { schemaVersion: 3, contentType: "article", presentationSubtype: "richArticle", title: "原题",
    summary: "原摘要", markdown: "", media: [], richText: { type: "doc", content: [{ type: "paragraph" }] } };
}

describe("original workbench document bridge", () => {
  it("can save and reopen every common style applied to one paragraph of a formatted article", () => {
    for (const component of buildDisplayTemplateAssetPack({ name: "通用组件" })!.components!) {
      const html = tagTemplateAssetSourceHtml(hydrateTemplateComponentWithText(component, "原文"), component.component_id, "system");
      const edited = replaceHtmlSourceBlocksAtIndex("<p>原文</p>\n<p>后文</p>", 0, 1, html);
      const result = readWorkbenchDocument(edited, document());
      const reopened = renderWorkbenchDocument(result);
      expect(reopened).toContain("原文");
      expect(reopened).toContain("后文");
      expect(renderWorkbenchDocument(readWorkbenchDocument(reopened, result))).toBe(reopened);
    }
  });
  it("retains the original paragraph component applied to current live editor text", () => {
    const html = '<p style="margin:0 0 18px;color:#1f2d26;font-size:16px;line-height:1.9;letter-spacing:0;" data-ww-source="template-asset" data-template-component-origin="system" data-template-component-root="1" data-template-asset-id="synthetic:common:paragraph">尚未失焦的正文输入</p>';
    expect(() => readWorkbenchDocument(html, document())).not.toThrow();
  });

  it("preserves the independent creation plan when the original editor saves body changes", () => {
    const original = document();
    original.contentPlan = { core_thesis: "真实规划", sections: [{ plan_section_id: "section_01", heading: "原章节" }] };
    const result = readWorkbenchDocument('<h2 data-plan-section-id="section_01">原章节</h2><p>修改后的正文</p>', original);
    expect(result.contentPlan).toEqual(original.contentPlan);
    expect(renderWorkbenchDocument(result)).toContain('data-plan-section-id="section_01"');
  });

  it("preserves original component metadata, structure and layout through the existing schema", () => {
    const html = '<section data-template-asset-id="component-a" data-template-component-origin="learned" '
      + 'data-template-component-root="1" style="padding:12px;border-left:4px solid #5e5ce6">'
      + '<h2 style="font-size:30px">章节标题</h2><p>前文<strong>重点</strong></p>'
      + '<blockquote data-quote-bg="#fff3bf" data-quote-accent="#5e5ce6"><p>引用正文</p></blockquote>'
      + '<ul><li><p>第一项</p></li><li><p>第二项</p></li></ul></section>';
    const converted = readWorkbenchDocument(html, document());
    const rendered = renderWorkbenchDocument(converted);
    expect(rendered).toContain('data-template-asset-id="component-a"');
    expect(rendered).toContain('data-template-component-origin="learned"');
    expect(rendered).toContain("30px");
    expect(rendered).toContain("border-left");
    expect(rendered).toContain("引用正文");
    expect(readWorkbenchDocument(rendered, converted).richText).toMatchObject({ type: "doc" });
    expect(converted.title).toBe("原题");
    expect(converted.summary).toBe("原摘要");
  });

  it("preserves the complete existing common component library including image placeholders", () => {
    const components = buildDisplayTemplateAssetPack({ name: "通用组件" })!.components!;
    for (const component of components) {
      const html = String(component.wechat_safe_html || component.normalized_html || component.raw_html || "");
      expect(() => renderWorkbenchDocument(readWorkbenchDocument(html, document())), html).not.toThrow();
    }
  });

  it("keeps immutable images, repetitions, media order and the separate cover", () => {
    const original = document();
    original.media = [inline, cover];
    original.richText.content = [{ type: "paragraph", content: [{ type: "text", text: "正文" }] },
      { type: "image", attrs: { assetId: "101", alt: "原图说明" } },
      { type: "image", attrs: { assetId: "101", alt: "再用原图" } }];
    const before = JSON.stringify(original);
    const html = renderWorkbenchDocument(original, images);
    expect(html.match(/<p><img/g)).toHaveLength(2);
    expect(html).toContain('src="blob:http://localhost/original-image"');
    expect(html).not.toContain("原图 1");
    const restored = readWorkbenchDocument(html, original, images);
    expect(restored.media).toEqual([inline, cover]);
    expect(restored.richText.content.filter((node) => node.type === "image")).toMatchObject(original.richText.content.slice(1));
    expect(restored.richText.content).toHaveLength(3);
    expect(JSON.stringify(restored.richText)).not.toContain("blob:");
    expect(JSON.stringify(original)).toBe(before);
  });

  it("preserves original planned image blocks, captions and resized image style", () => {
    const original = document();
    original.media = [inline];
    const html = generatedInlineImageSourceHtml(images.get("101"), "说明", "img_1", "原配图提示", "原配图说明", 65);
    const result = readWorkbenchDocument(html, original, images);
    const rendered = renderWorkbenchDocument(result, images);
    expect(result.richText.content[0]).toMatchObject({ type: "templateImageBlock",
      attrs: { "data-image-id": "img_1", "data-image-width": "65", "data-image-prompt": "原配图提示" },
      content: [{ type: "image", attrs: { assetId: "101" } }, { type: "templateImageCaption" }] });
    expect(rendered).toContain("65%");
    expect(rendered).toContain("原配图说明");
    expect(rendered).toContain('data-plan-anchor-role="image"');
    expect(readWorkbenchDocument(rendered, result, images).media).toEqual([inline]);
  });

  it("removes deleted inline references and restores them from the host undo evidence", () => {
    const original = document();
    original.media = [inline, cover];
    const removed = readWorkbenchDocument("<p>已删插图</p>", original, images);
    expect(removed.media).toEqual([cover]);
    const restored = readWorkbenchDocument('<p>恢复</p><img src="blob:http://localhost/original-image" alt="图">',
      removed, images, [inline, cover]);
    expect(restored.media).toEqual([inline, cover]);
    expect(() => readWorkbenchDocument('<img src="blob:http://localhost/original-image">', removed, images)).toThrow("原图证据");
  });

  it("strips original preview editing state while retaining component identity", () => {
    const result = readWorkbenchDocument('<p class="is-preview-active" contenteditable="true" spellcheck="false" '
      + 'data-preview-block-index="0" data-template-asset-id="component-a">正文</p>', document());
    const html = renderWorkbenchDocument(result);
    expect(html).not.toMatch(/contenteditable|data-preview-|is-preview-active/);
    expect(html).toContain('data-template-asset-id="component-a"');
  });

  it("retains ordinary links, empty lines and rectangular tables", () => {
    const html = '<p><a href="https://example.com/docs">资料</a></p><p></p>'
      + '<table><tbody><tr><th data-header-bg="#fff3bf"><p>字段</p></th><th><p>值</p></th></tr>'
      + '<tr><td><p>A</p></td><td><p>B</p></td></tr></tbody></table>';
    const result = readWorkbenchDocument(html, document());
    const output = renderWorkbenchDocument(result);
    expect(output).toContain('href="https://example.com/docs"');
    expect(output).toContain("<table");
    expect(output).toContain("字段");
    expect(result.richText.content[1]).toMatchObject({ type: "paragraph" });
  });

  it.each(['<script>alert(1)</script><p>正文</p>', '<p onclick="alert(1)">正文</p>',
    '<p style="background:url(https://evil.test/image)">正文</p>', '<p style="position:fixed">正文</p>',
    '<svg><text>图形</text></svg>', '<p data-unknown-index="1">正文</p>',
    '<a href="javascript:alert(1)">文字</a>', '<span title="未支持说明">正文</span>',
    '<img src="https://evil.test/image.png">', '<img src="data:image/png;base64,AA==">',
    '<img src="blob:http://localhost/unknown">',
    '<img src="blob:http://localhost/original-image" data-pip-asset-id="102">',
  ])("rejects unsupported or unsafe HTML without changing the original: %s", (html) => {
    const original = document();
    const before = JSON.stringify(original);
    expect(() => readWorkbenchDocument(html, original, images)).toThrow();
    expect(JSON.stringify(original)).toBe(before);
  });

  it("rejects missing or ambiguous image URLs instead of displaying an image placeholder", () => {
    const original = document();
    original.media = [inline];
    original.richText.content = [{ type: "image", attrs: { assetId: "101", alt: "原图" } }];
    expect(() => renderWorkbenchDocument(original)).toThrow("尚未加载");
    expect(() => renderWorkbenchDocument(original, new Map([["101", "https://example.com/x.png"]]))).toThrow("展示地址");
    expect(() => renderWorkbenchDocument(original, new Map([["101", "blob:test"], ["102", "blob:test"]]))).toThrow("重复");
  });

  it("requires explicit conversion of Markdown and refuses unsupported JSON attributes", () => {
    const original = document();
    expect(() => renderWorkbenchDocument({ ...original, schemaVersion: 1, markdown: "原始 Markdown", richText: undefined } as unknown as ContentDocument)).toThrow("转换");
    original.richText.content = [{ type: "paragraph", attrs: { unknown: "original" } }];
    expect(() => renderWorkbenchDocument(original)).toThrow();
  });
});
