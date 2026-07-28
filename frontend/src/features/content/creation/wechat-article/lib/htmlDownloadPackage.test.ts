import { beforeEach, describe, expect, it, vi } from "vitest";

import { buildHtmlDownloadPackage, cleanPreviewHtmlForDownload } from "./htmlDownloadPackage";

function createDownloadDoc() {
  const doc = document.implementation.createHTMLDocument("download");
  doc.head.innerHTML = '<style id="pip-preview-interaction-style">.is-preview-active{outline:1px solid red}</style>';
  doc.body.innerHTML = `
    <div id="pip-preview-toolbar"><button>下载</button></div>
    <p class="intro is-preview-active is-preview-inline-editing" data-preview-source-index="0" contenteditable="true" spellcheck="false">第一段</p>
    <div class="pip-preview-image-resize-popover">resize</div>
  `;
  return doc;
}

describe("htmlDownloadPackage", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it("removes preview-only toolbar, frame state and editing attributes from exported html", () => {
    const html = cleanPreviewHtmlForDownload(createDownloadDoc());

    expect(html).toContain('<p class="intro">第一段</p>');
    expect(html).not.toContain("pip-preview-toolbar");
    expect(html).not.toContain("pip-preview-interaction-style");
    expect(html).not.toContain("pip-preview-image-resize-popover");
    expect(html).not.toContain("is-preview-active");
    expect(html).not.toContain("data-preview-source-index");
    expect(html).not.toContain("contenteditable");
  });

  it("packages data-uri images into the images folder and rewrites html src", async () => {
    const doc = createDownloadDoc();
    doc.body.insertAdjacentHTML(
      "beforeend",
      '<img src="data:image/png;base64,aGk=" srcset="https://example.test/a.png 2x" alt="配图">'
    );

    const result = await buildHtmlDownloadPackage(doc, { htmlFileName: "文章.html" });
    const zipText = new TextDecoder().decode(await result.zip.arrayBuffer());

    expect(result.imageCount).toBe(1);
    expect(result.failedImageCount).toBe(0);
    expect(result.html).toContain('src="images/image-001.png"');
    expect(result.html).not.toContain("data:image/png");
    expect(result.html).not.toContain("srcset=");
    expect(zipText).toContain("文章.html");
    expect(zipText).toContain("images/image-001.png");
  });

  it("fetches regular image urls with credentials before adding them to the package", async () => {
    const doc = document.implementation.createHTMLDocument("download");
    doc.body.innerHTML = '<p>正文</p><img src="/material/images/a.webp" alt="配图">';
    const fetchResource = vi.fn(async () => new Response(new Blob(["image"], { type: "image/webp" })));

    const result = await buildHtmlDownloadPackage(doc, {
      baseUrl: "https://pip.test/articles/new",
      fetchResource,
    });

    expect(fetchResource).toHaveBeenCalledWith("https://pip.test/material/images/a.webp", { credentials: "include" });
    expect(result.imageCount).toBe(1);
    expect(result.html).toContain('src="images/image-001.webp"');
  });
});
