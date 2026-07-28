import { describe, expect, it } from "vitest";

import { escapeHtml, isDomElement } from "./dom";

describe("dom", () => {
  it("detects DOM element nodes by nodeType", () => {
    expect(isDomElement(document.createElement("div"))).toBe(true);
    expect(isDomElement(document.createTextNode("text"))).toBe(false);
    expect(isDomElement(null)).toBe(false);
    expect(isDomElement({ nodeType: 1 })).toBe(true);
  });

  it("escapes html-sensitive characters in the existing order", () => {
    expect(escapeHtml(`<section data-title="A&B">'正文'</section>`)).toBe(
      "&lt;section data-title=&quot;A&amp;B&quot;&gt;&#39;正文&#39;&lt;/section&gt;"
    );
  });

  it("keeps existing empty fallback semantics", () => {
    expect(escapeHtml(null)).toBe("");
    expect(escapeHtml(undefined)).toBe("");
    expect(escapeHtml(0)).toBe("");
    expect(escapeHtml(false)).toBe("");
  });
});
