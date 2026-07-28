import { describe, expect, it } from "vitest";

import {
  convertTemplateContainerSyntaxToHtml,
  looksLikeHtmlMarkup,
  looksLikeMarkdownBlockContent,
  markdownishHtmlBlocks,
} from "./markdownishHtml";

describe("markdownishHtml", () => {
  it("converts markdown-like headings, inline syntax, lists and tables to html blocks", () => {
    expect(
      markdownishHtmlBlocks(`# 标题

正文 **重点** 和 *倾斜* 和 \`code\` <script>

- A
- B

| 项 | 值 |
| --- | --- |
| A | B |`)
    ).toBe(
      "<h1>标题</h1>\n<p>正文 <strong>重点</strong> 和 <em>倾斜</em> 和 <code>code</code> &lt;script&gt;</p>\n<ul><li>A</li><li>B</li></ul>\n<table><thead><tr><th>项</th><th>值</th></tr></thead><tbody><tr><td>A</td><td>B</td></tr></tbody></table>"
    );
  });

  it("keeps existing html blocks unchanged", () => {
    expect(markdownishHtmlBlocks("<section><p>已有</p></section>")).toBe("<section><p>已有</p></section>");
  });

  it("converts lead and summary template containers", () => {
    expect(
      convertTemplateContainerSyntaxToHtml(`:::lead
开头 **重点**

第二段
:::`)
    ).toBe('<section data-template-block="lead"><p>开头 <strong>重点</strong></p><p>第二段</p></section>');

    expect(
      convertTemplateContainerSyntaxToHtml(`:::summary
- A
2. B
:::`)
    ).toBe('<section data-template-block="summary"><ul><li>A</li><li>B</li></ul></section>');
  });

  it("converts cards, compare and cta template containers", () => {
    expect(
      convertTemplateContainerSyntaxToHtml(`:::cards
卡片一::正文一
只有正文
:::`)
    ).toBe(
      '<section data-template-block="cards"><article><h3>卡片一</h3><p>正文一</p></article><article><h3>只有正文</h3><p>只有正文</p></article></section>'
    );

    expect(
      convertTemplateContainerSyntaxToHtml(`:::compare 左|右
A|B
:::`)
    ).toBe(
      '<table data-template-block="compare"><thead><tr><th>左</th><th>右</th></tr></thead><tbody><tr><td>A</td><td>B</td></tr></tbody></table>'
    );

    expect(
      convertTemplateContainerSyntaxToHtml(`:::cta
点击 '开始'
:::`)
    ).toBe('<section data-template-block="cta"><p>点击 &#39;开始&#39;</p></section>');
  });

  it("keeps detection helpers aligned with the editor normalization gate", () => {
    expect(looksLikeHtmlMarkup("<p>正文</p>")).toBe(true);
    expect(looksLikeHtmlMarkup("正文")).toBe(false);
    expect(looksLikeMarkdownBlockContent("# 标题\n正文")).toBe(true);
    expect(looksLikeMarkdownBlockContent("| A | B |\n| --- | --- |")).toBe(true);
    expect(looksLikeMarkdownBlockContent("正文")).toBe(false);
  });
});
