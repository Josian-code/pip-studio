import { beforeEach, describe, expect, it } from "vitest";

import {
  parsePreviewEditedElement,
  previewInlineTagNameFromHtml,
  serializePreviewEditedNode,
  syncElementAttrs,
} from "./previewEditedNode";

function parseSerialized(html: string) {
  const template = document.createElement("template");
  template.innerHTML = html;
  return template.content.firstElementChild;
}

describe("previewEditedNode", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it("syncs element attributes by replacing the full target attribute set", () => {
    const target = document.createElement("body");
    target.setAttribute("class", "old");
    target.setAttribute("data-old", "1");
    const source = document.createElement("body");
    source.setAttribute("class", "new");
    source.setAttribute("data-next", "2");

    syncElementAttrs(target, source);

    expect(target.getAttribute("class")).toBe("new");
    expect(target.getAttribute("data-next")).toBe("2");
    expect(target.hasAttribute("data-old")).toBe(false);

    syncElementAttrs(target, null);

    expect(target.getAttribute("class")).toBe("new");
  });

  it("serializes only element nodes and strips preview editing annotations from the clone", () => {
    const node = document.createElement("p");
    node.className = "keep is-preview-active pip-preview-ai-mark pip-preview-ai-mark--ai";
    node.setAttribute("data-preview-source-index", "2");
    node.setAttribute("data-preview-ai-mark", "ai");
    node.setAttribute("contenteditable", "true");
    node.setAttribute("spellcheck", "false");
    node.setAttribute("title", "AI 味标记：原因");
    node.textContent = "正文";

    const serialized = serializePreviewEditedNode(node);

    expect(serialized).toBe('<p class="keep">正文</p>');
    expect(node.getAttribute("data-preview-source-index")).toBe("2");
    expect(node.getAttribute("data-preview-ai-mark")).toBe("ai");
    expect(serializePreviewEditedNode(document.createTextNode("text"))).toBe("");
    expect(serializePreviewEditedNode(null)).toBe("");
  });

  it("normalizes quote line state before serializing and preserves the original mutation", () => {
    const quote = document.createElement("blockquote");
    quote.innerHTML = "<p>引用内容</p>";

    const serialized = serializePreviewEditedNode(quote);
    const parsed = parseSerialized(serialized);

    expect(quote.getAttribute("data-quote-line")).toBe("0");
    expect(parsed?.getAttribute("data-quote-line")).toBe("0");
    expect((parsed as HTMLElement).style.borderLeftStyle).toBe("none");
    expect((parsed as HTMLElement).style.borderLeftWidth).toBe("0px");
    expect((parsed as HTMLElement).style.borderLeftColor).toBe("transparent");
  });

  it("keeps visible quote accents when the source declares data-quote-line", () => {
    const quote = document.createElement("blockquote");
    quote.setAttribute("data-quote-line", "1");
    quote.style.borderLeft = "4px solid #123456";
    quote.textContent = "引用内容";

    const serialized = serializePreviewEditedNode(quote);
    const parsed = parseSerialized(serialized) as HTMLElement;

    expect(parsed.getAttribute("data-quote-line")).toBe("1");
    expect(parsed.style.borderLeftColor).toBe("rgb(18, 52, 86)");
  });

  it("normalizes table header text styles and removes descendant color overrides", () => {
    const table = document.createElement("table");
    table.innerHTML = `
      <thead>
        <tr>
          <th data-header-bg="#ffffff"><span style="color: red; -webkit-text-fill-color: red;" color="red">表头</span></th>
        </tr>
      </thead>
    `;

    const serialized = serializePreviewEditedNode(table);
    const parsed = parseSerialized(serialized) as HTMLTableElement;
    const th = parsed.querySelector("th") as HTMLTableCellElement;
    const span = parsed.querySelector("span") as HTMLSpanElement;

    expect(th.style.color).toBe("rgb(31, 45, 38)");
    expect(span.getAttribute("style")).toBeNull();
    expect(span.hasAttribute("color")).toBe(false);
    expect(table.querySelector("th")?.style.color).toBe("rgb(31, 45, 38)");
  });

  it("parses the first element from edited html and ignores text/comment nodes", () => {
    const doc = document.implementation.createHTMLDocument("parse-test");

    const element = parsePreviewEditedElement('  text <!-- c --> <h2 data-x="1">标题</h2><p>正文</p>', doc);

    expect(element?.tagName).toBe("H2");
    expect(element?.getAttribute("data-x")).toBe("1");
    expect(parsePreviewEditedElement(" text only ", doc)).toBeNull();
    expect(parsePreviewEditedElement(0, doc)).toBeNull();
  });

  it("extracts inline tag names from html with existing fallback behavior", () => {
    expect(previewInlineTagNameFromHtml(" <BLOCKQUOTE>引用</BLOCKQUOTE> ")).toBe("blockquote");
    expect(previewInlineTagNameFromHtml("plain text")).toBe("");
    expect(previewInlineTagNameFromHtml("")).toBe("");
  });
});
