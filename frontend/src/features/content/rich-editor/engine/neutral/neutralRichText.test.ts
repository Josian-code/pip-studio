import { describe, expect, it } from "vitest";
import { generateJSON, getSchema } from "@tiptap/core";
import { buildDisplayTemplateAssetPack } from "@/features/material/assets";
import { createNeutralRichExtensions, creationStyleAllowed, readNeutralRichText, neutralRichTextHtml } from "./neutralRichText";
import type { RichTextDocument } from "@/entities/content";

const extensions = createNeutralRichExtensions();
const schema = getSchema(extensions);

describe("original editor layout persistence", () => {
  it("preserves original writing components through JSON and HTML roundtrips", () => {
    const pack = buildDisplayTemplateAssetPack({ name: "通用写作组件" })!;
    expect(pack.components?.length).toBeGreaterThan(5);
    for (const component of pack.components ?? []) {
      const html = String(component.wechat_safe_html || component.normalized_html || component.raw_html || "");
      const document = generateJSON(html, extensions) as RichTextDocument;
      expect(() => readNeutralRichText(document, schema), JSON.stringify(document)).not.toThrow();
      const restored = generateJSON(neutralRichTextHtml(document), extensions) as RichTextDocument;
      expect(readNeutralRichText(restored, schema).textContent).toBe(readNeutralRichText(document, schema).textContent);
      const styles = JSON.stringify(document).match(/"style":"[^"]+"/g) ?? [];
      expect(styles.length).toBeGreaterThan(0);
      for (const style of styles) {
        const raw = globalThis.document.createElement("div");
        raw.setAttribute("style", JSON.parse(`{${style}}`).style);
        const htmlHost = globalThis.document.createElement("div");
        htmlHost.innerHTML = neutralRichTextHtml(restored);
        expect([...htmlHost.querySelectorAll<HTMLElement>("[style]")].some((element) =>
          [...raw.style].every((property) => element.style.getPropertyValue(property) === raw.style.getPropertyValue(property))
        ), `${component["name"]}: ${raw.getAttribute("style")}\n${htmlHost.innerHTML}`).toBe(true);
      }
    }
  });

  it.each(["background:url(https://evil.test/a)", "position:fixed;inset:0", "color:expression(alert(1))",
    "color:var(--secret)", "color:red;@import 'evil'", "background:u\\72l(evil)", "color:red/*x*/"])(
    "rejects unsafe or unsupported layout without altering the draft: %s", (style) => {
      expect(creationStyleAllowed(style)).toBe(false);
      expect(() => readNeutralRichText({ type: "doc", content: [{ type: "paragraph", attrs: { style },
        content: [{ type: "text", text: "原正文" }] }] }, schema)).toThrow();
    },
  );

  it("keeps title, quote and table colors instead of reducing them to plain text", () => {
    const document = generateJSON('<section style="padding:12px;border-left:4px solid #5e5ce6"><h2 style="font-size:30px">标题</h2><blockquote data-quote-bg="#fff3bf" data-quote-accent="#5e5ce6"><p>引用</p></blockquote><table><tr><th data-header-bg="#fff3bf"><p>表头</p></th></tr></table></section>', extensions) as RichTextDocument;
    expect(() => readNeutralRichText(document, schema)).not.toThrow();
    const html = neutralRichTextHtml(document);
    expect(html).toContain("border-left");
    expect(html).toContain("background-color");
    expect(html).toContain("30px");
  });
});
