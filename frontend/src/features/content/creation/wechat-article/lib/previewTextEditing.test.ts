import { describe, expect, it } from "vitest";

import {
  normalizePreviewPlainTextHtml,
  previewFragmentHtml,
  previewFragmentText,
  previewRangeCoversWholeNode,
  previewTextCompareKey,
  unwrapPreviewAnchor,
} from "./previewTextEditing";

describe("previewTextEditing", () => {
  it("normalizes plain text into escaped preview html lines with existing fallback semantics", () => {
    expect(normalizePreviewPlainTextHtml("  第一行  \n\n第二 <行> & \"引号\" '单引号'  ")).toBe(
      "第一行<br>第二 &lt;行&gt; &amp; &quot;引号&quot; &#39;单引号&#39;"
    );
    expect(normalizePreviewPlainTextHtml(" \u00a0 \n ")).toBe("<br>");
    expect(normalizePreviewPlainTextHtml(0)).toBe("<br>");
  });

  it("unwraps anchors by moving children before removing the anchor", () => {
    const paragraph = document.createElement("p");
    paragraph.innerHTML = '前<a href="/x"><strong>链接</strong><span>文本</span></a>后';
    const anchor = paragraph.querySelector("a") as HTMLAnchorElement;

    expect(unwrapPreviewAnchor(anchor)).toBe(true);
    expect(paragraph.innerHTML).toBe("前<strong>链接</strong><span>文本</span>后");
    expect(unwrapPreviewAnchor(anchor)).toBe(false);
    expect(unwrapPreviewAnchor(document.createTextNode("x"))).toBe(false);
  });

  it("serializes cloned fragments without mutating the source fragment", () => {
    const fragment = document.createDocumentFragment();
    const strong = document.createElement("strong");
    strong.textContent = "加粗";
    fragment.append("  前  ", strong, document.createTextNode(" 后 "));

    expect(previewFragmentHtml(fragment)).toBe("前  <strong>加粗</strong> 后");
    expect(previewFragmentText(fragment)).toBe("前 加粗 后");
    expect(fragment.childNodes.length).toBe(3);
  });

  it("builds whitespace-insensitive compare keys with old falsy fallback behavior", () => {
    expect(previewTextCompareKey(" a \n b\tc ")).toBe("abc");
    expect(previewTextCompareKey(0)).toBe("");
    expect(previewTextCompareKey(null)).toBe("");
  });

  it("detects whether a range covers all visible text inside a node", () => {
    const node = document.createElement("p");
    node.innerHTML = "第一 <span>第二</span>";
    const range = document.createRange();
    range.selectNodeContents(node);

    expect(previewRangeCoversWholeNode(range, node)).toBe(true);

    const partialRange = document.createRange();
    const text = node.firstChild as Text;
    partialRange.setStart(text, 0);
    partialRange.setEnd(text, 2);

    expect(previewRangeCoversWholeNode(partialRange, node)).toBe(false);
    expect(previewRangeCoversWholeNode(null, node)).toBe(false);
    expect(previewRangeCoversWholeNode(range, document.createTextNode("第一第二"))).toBe(false);
  });
});
