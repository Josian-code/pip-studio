// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { hydrateTemplateComponentWithText } from "./templateComponentMatching";

describe("template style replacement preserves user text", () => {
  const original = "保留原文 <不能作为标签> & 所有事实";
  it.each([
    '<p style="color:#1677ff">旧模板示例</p>',
    '<section><p style="font-size:20px">{{paragraph_001}}</p><span>示例标签</span></section>',
    '<section><p>{{text}}</p><p>模板附带的示例内容</p></section>',
    '<ul><li>{{item_a}}</li><li>{{item_b}}</li><li>{{item_c}}</li></ul>',
  ])("retains all user text without template sample text: %s", (html) => {
    const result = hydrateTemplateComponentWithText({ normalized_html: html, component_type: "paragraph_block" }, original);
    const doc = new DOMParser().parseFromString(result, "text/html");
    expect(doc.body.textContent).toBe(original);
    expect(doc.body.querySelector("不能作为标签")).toBeNull();
  });

  it("keeps inline style for an old component without slots", () => {
    const result = hydrateTemplateComponentWithText({ normalized_html: '<p style="color:#1677ff">旧模板示例</p>' }, original);
    expect(result).toContain('style="color:#1677ff"');
  });

  it("does not replace existing text with an image-only component", () => {
    expect(hydrateTemplateComponentWithText({ normalized_html: '<img src="https://example.com/test.png">' }, original)).toBe("");
  });
});
