// @vitest-environment jsdom
import { createApp, defineComponent, h, nextTick, ref } from "vue";
import { describe, expect, it, vi } from "vitest";
import type { RichTextDocument } from "@/entities/content";
import RichPreviewEditor from "./RichPreviewEditor.vue";
import { hydrateTemplateComponentWithText } from "../../creation/wechat-article/lib/templateComponentMatching";

vi.mock("@/shared/lib/notification", () => ({ appMessage: { info: vi.fn(), warning: vi.fn(), success: vi.fn(), error: vi.fn() } }));

describe("original editor in creation", () => {
  it("replaces a component's style without replacing its text and emits the stored JSON", async () => {
    const host = document.createElement("div");
    document.body.append(host);
    const value = ref<RichTextDocument>({ type: "doc", content: [{ type: "paragraph", content: [{ type: "text", text: "保留这段原正文" }] }] });
    const editor = ref<InstanceType<typeof RichPreviewEditor> | null>(null);
    const app = createApp(defineComponent({ setup: () => () => h(RichPreviewEditor, {
      ref: editor, documentValue: value.value,
      "onUpdate:documentValue": (next) => { value.value = next; },
    }) }));
    try {
      app.mount(host);
      await nextTick();
      editor.value?.focusLogicalBlock(0);
      await nextTick();
      expect(editor.value?.replaceCurrentBlock((text) => `<blockquote style="border-left:4px solid #07c160"><p>${text}</p></blockquote>`,
        { componentId: "quote", componentOrigin: "system" })).toBe(true);
      await nextTick();
      expect(JSON.stringify(value.value)).toContain("保留这段原正文");
      expect(host.querySelector("blockquote")?.textContent).toBe("保留这段原正文");
      expect(JSON.stringify(value.value)).toContain("border-left:4px solid #07c160");
      expect(editor.value?.replaceCurrentBlock((text) => `<section style="padding:12px"><p>${text}</p></section>`,
        { componentId: "callout", componentOrigin: "system" })).toBe(true);
      await nextTick();
      expect(host.querySelector("blockquote")).toBeNull();
      expect(host.querySelector("section")?.textContent).toBe("保留这段原正文");
      expect(editor.value?.replaceCurrentBlock((text) => hydrateTemplateComponentWithText({
        normalized_html: '<p style="color:#1677ff">模板原有示例文案</p>',
      }, text), { componentId: "imported-paragraph", componentOrigin: "template" })).toBe(true);
      await nextTick();
      expect(host.querySelector(".tiptap")?.textContent).toBe("保留这段原正文");
      expect(JSON.stringify(value.value)).not.toContain("模板原有示例文案");
    } finally {
      app.unmount();
      host.remove();
    }
  });
});
