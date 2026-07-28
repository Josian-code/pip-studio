import { describe, expect, it } from "vitest";

import { TABLE_HEADER_THEME_VALUE } from "../config";
import { buildPreviewPickedTableHtml, previewTableCellParagraphHtml } from "./previewTable";

function countMatches(value: string, pattern: RegExp): number {
  return value.match(pattern)?.length || 0;
}

describe("previewTable", () => {
  it("builds table cell paragraph html with existing blank fallback and text escaping", () => {
    expect(previewTableCellParagraphHtml()).toBe('<p style="margin: 0; min-height: 24px; line-height: 24px;"><br></p>');
    expect(previewTableCellParagraphHtml(0)).toBe(
      '<p style="margin: 0; min-height: 24px; line-height: 24px;"><br></p>'
    );
    expect(previewTableCellParagraphHtml(' A & <B>\n "quote" \' ')).toBe(
      '<p style="margin: 0; min-height: 24px; line-height: 24px;">A &amp; &lt;B&gt;<br>&quot;quote&quot; &#39;</p>'
    );
  });

  it("normalizes nbsp and removes blank lines inside cell content", () => {
    expect(previewTableCellParagraphHtml(" A\u00a0B\n\n  \nC ")).toBe(
      '<p style="margin: 0; min-height: 24px; line-height: 24px;">A B<br>C</p>'
    );
  });

  it("builds themed header tables and body rows", () => {
    const html = buildPreviewPickedTableHtml(2, 2, TABLE_HEADER_THEME_VALUE, {
      themeGradient: "linear-gradient(test)",
    });

    expect(html).toContain('<thead style="background: linear-gradient(test); color: #ffffff;">');
    expect(countMatches(html, /<th[\s>]/g)).toBe(2);
    expect(countMatches(html, /<td[\s>]/g)).toBe(2);
    expect(countMatches(html, /data-header-theme="1"/g)).toBe(2);
    expect(html).toContain("<tbody>");
  });

  it("builds custom header color tables with normalized text color and minimum size", () => {
    const html = buildPreviewPickedTableHtml(0, 0, "#ffffff");

    expect(countMatches(html, /<th[\s>]/g)).toBe(1);
    expect(countMatches(html, /<td[\s>]/g)).toBe(0);
    expect(html).toContain('data-cell-bg="#ffffff"');
    expect(html).toContain('data-header-bg="#ffffff"');
    expect(html).toContain("color: #1f2d26");
    expect(html).not.toContain("<tbody>");
  });
});
