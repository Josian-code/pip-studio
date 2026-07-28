import { describe, expect, it } from "vitest";

import {
  normalizePreviewQuoteLineStyles,
  previewQuoteAccentVisible,
  suppressPreviewQuoteAccent,
} from "./previewQuoteDom";

describe("previewQuoteDom", () => {
  it("uses fallback for non-elements and data-quote-line attributes when present", () => {
    const quote = document.createElement("blockquote");

    expect(previewQuoteAccentVisible(null, true)).toBe(true);
    expect(previewQuoteAccentVisible(null, false)).toBe(false);

    quote.setAttribute("data-quote-line", "1");
    expect(previewQuoteAccentVisible(quote)).toBe(true);

    quote.setAttribute("data-quote-line", "0");
    quote.style.borderLeft = "4px solid red";
    expect(previewQuoteAccentVisible(quote)).toBe(false);
  });

  it("detects visible quote accents from inline border style and width", () => {
    const quote = document.createElement("blockquote");

    expect(previewQuoteAccentVisible(quote)).toBe(false);

    quote.style.borderLeftStyle = "solid";
    quote.style.borderLeftWidth = "4px";
    expect(previewQuoteAccentVisible(quote)).toBe(true);

    quote.style.borderLeftStyle = "none";
    expect(previewQuoteAccentVisible(quote)).toBe(false);

    quote.style.borderLeftStyle = "solid";
    quote.style.borderLeftWidth = "0";
    expect(previewQuoteAccentVisible(quote)).toBe(false);
  });

  it("suppresses blockquote accents without touching non-blockquote nodes", () => {
    const paragraph = document.createElement("p");
    paragraph.style.borderLeft = "4px solid red";
    suppressPreviewQuoteAccent(paragraph);
    expect(paragraph.getAttribute("data-quote-line")).toBeNull();
    expect(paragraph.style.borderLeftStyle).toBe("solid");

    const quote = document.createElement("blockquote");
    quote.style.borderLeft = "4px solid red";
    suppressPreviewQuoteAccent(quote);
    expect(quote.getAttribute("data-quote-line")).toBe("0");
    expect(quote.style.borderLeftStyle).toBe("none");
    expect(quote.style.borderLeftWidth).toBe("0px");
    expect(quote.style.borderLeftColor).toBe("transparent");
  });

  it("normalizes quote line styles across a root subtree", () => {
    const root = document.createElement("section");
    root.innerHTML = `
      <blockquote data-quote-line="1" style="border-left: 4px solid red;">keep attr</blockquote>
      <blockquote style="border-left: 4px solid blue;">keep visible style</blockquote>
      <blockquote>hide missing style</blockquote>
      <div><blockquote data-quote-line="0" style="border-left: 4px solid green;">hide attr</blockquote></div>
    `;

    const [keepAttr, keepVisible, hideMissing, hideAttr] = Array.from(root.querySelectorAll("blockquote"));
    expect(keepAttr).toBeDefined();
    expect(keepVisible).toBeDefined();
    expect(hideMissing).toBeDefined();
    expect(hideAttr).toBeDefined();

    normalizePreviewQuoteLineStyles(root);

    expect(keepAttr?.getAttribute("data-quote-line")).toBe("1");
    expect(keepAttr?.style.borderLeftStyle).toBe("solid");
    expect(keepVisible?.getAttribute("data-quote-line")).toBeNull();
    expect(keepVisible?.style.borderLeftStyle).toBe("solid");
    expect(hideMissing?.getAttribute("data-quote-line")).toBe("0");
    expect(hideMissing?.style.borderLeftStyle).toBe("none");
    expect(hideAttr?.getAttribute("data-quote-line")).toBe("0");
    expect(hideAttr?.style.borderLeftStyle).toBe("none");
  });
});
