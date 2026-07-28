import { describe, expect, it } from "vitest";

import { normalizePublishPreviewDocument } from "./publishPreviewDocument";

describe("normalizePublishPreviewDocument", () => {
  it("keeps the doctype and normalizes preview headings outside template assets", () => {
    const result = normalizePublishPreviewDocument(`<!doctype html>
      <html>
        <head></head>
        <body>
          <h2 style="border-left: 4px solid #abc">标题</h2>
          <section data-template-asset-id="asset-1"><h2>模板标题</h2></section>
        </body>
      </html>`);

    expect(result.startsWith("<!doctype html>\n")).toBe(true);
    expect(result).toContain("font-size: 30px");
    expect(result).toContain("border-left: 4px solid rgb(170, 187, 204)");
    expect(result).toContain('data-publish-preview-scrollbar="hidden"');
    expect(result).toContain("<h2>模板标题</h2>");
  });

  it("normalizes failed inline image slots without changing successful slots", () => {
    const result = normalizePublishPreviewDocument(`
      <html>
        <body>
          <div data-ai-inline-image-slot data-image-status="pending">
            <strong>图片</strong><span>All providers failed: status=500</span>
          </div>
          <div data-ai-inline-image-slot data-image-status="completed">
            <strong>图片已生成</strong><span>正常内容</span>
          </div>
        </body>
      </html>`);

    expect(result).toContain('data-image-status="failed"');
    expect(result).toContain("配图生成失败");
    expect(result).toContain("配图暂时没有生成成功，可以返回编辑页重新生成。");
    expect(result).toContain('data-image-status="completed"');
    expect(result).toContain("图片已生成");
  });
});
