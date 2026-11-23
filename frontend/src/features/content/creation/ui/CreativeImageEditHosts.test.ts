// @vitest-environment jsdom
import { createApp, defineComponent, h, nextTick } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ContentDocument, ContentImageEvidence } from "../api/content-revision.api";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import CreativeArticleDocument from "./CreativeArticleDocument.vue";
import CreativeGalleryDocument from "./CreativeGalleryDocument.vue";

vi.mock("@/shared/ui", async () => {
  const { defineComponent: component, h: element } = await import("vue");
  const button = component({ props: ["disabled"], setup(props, { attrs, slots }) {
    return () => element("button", { ...attrs, disabled: props.disabled }, slots["default"]?.());
  } });
  const field = (tag: string) => component({ setup(_, { attrs }) {
    return () => element(tag, attrs);
  } });
  return {
    AppButton: button, AppInput: field("input"), AppTextarea: field("textarea"),
    AppTooltip: component({ setup(_, { slots }) { return () => slots["default"]?.(); } }),
    AppModal: component({ setup() { return () => null; } }),
    AppSelect: component({ setup() { return () => element("select"); } }),
    AppAlert: component({ setup() { return () => null; } }),
  };
});
vi.mock("../wechat-article/ui/WriterWorkbenchRouteView.vue", () => ({
  default: defineComponent({ setup() { return () => h("div"); } }),
}));
vi.mock("@/features/content/rich-editor", async () => {
  const { defineComponent: component, h: element } = await import("vue");
  return {
    ToolbarButton: component({ props: ["label", "disabled"], emits: ["press"],
      setup(props, { emit }) { return () => element("button", {
        "aria-label": props.label, disabled: props.disabled, onClick: () => emit("press"),
      }); } }),
    NeutralRichTextEditor: component({ setup() { return () => element("div"); } }),
    previewNeutralMarkdownConversion: vi.fn(), neutralRichTextHtml: vi.fn(() => ""),
    neutralImageIds: vi.fn(() => ["101"]),
  };
});
vi.mock("@/features/material", async () => {
  const { defineComponent: component, h: element } = await import("vue");
  return {
    ImmutableImagePicker: component({ setup() { return () => null; } }),
    ImmutableImagePreview: component({ setup() { return () => element("span"); } }),
    useImmutableImageUrls: () => ({ acquire: vi.fn(() => ({
      url: Promise.resolve("https://images.example.test/101.png"), release: vi.fn(),
    })), release: vi.fn() }),
  };
});

const evidence: ContentImageEvidence = { schemaVersion: 1, contentType: "image/png", sizeBytes: 512,
  width: 1024, height: 1024, checksum: "a".repeat(64) };
const gallery: Extract<ContentDocument, { schemaVersion: 4 }> = {
  schemaVersion: 4, contentType: "image", presentationSubtype: "imageGallery", title: "图集",
  summary: "", markdown: "", media: [
    { role: "gallery", assetId: "101", image: evidence },
    { role: "gallery", assetId: "101", image: evidence },
  ],
};
const article: Extract<ContentDocument, { schemaVersion: 3 }> = {
  schemaVersion: 3, contentType: "article", presentationSubtype: null, title: "文章",
  summary: "", markdown: "", media: [
    { role: "inline", assetId: "101", image: evidence },
    { role: "cover", assetId: "101", image: evidence },
  ],
  richText: { type: "doc", content: [
    { type: "image", attrs: { assetId: "101", alt: "第一张" } },
    { type: "paragraph", content: [{ type: "text", text: "正文" }] },
    { type: "image", attrs: { assetId: "101", alt: "第二张" } },
  ] },
};

describe("real image edit hosts", () => {
  const cleanups: Array<() => void> = [];
  afterEach(() => { for (const cleanup of cleanups.splice(0)) cleanup(); });

  async function mount(source: ContentDocument) {
    const targets: ImageEditTarget[] = [];
    const changes: ContentDocument[] = [];
    const host = document.createElement("div");
    document.body.append(host);
    const app = createApp(defineComponent({ setup() {
      return () => {
        const props = { workspaceId: "11", readOnly: false, saving: false,
          onEditImage: (target: ImageEditTarget) => targets.push(target),
          onChange: (value: ContentDocument) => changes.push(value) };
        return source.schemaVersion === 4
          ? h(CreativeGalleryDocument, { ...props, document: source })
          : h(CreativeArticleDocument, { ...props, document: source });
      };
    } }));
    app.mount(host);
    cleanups.push(() => { app.unmount(); host.remove(); });
    await nextTick();
    return { host, targets, changes };
  }

  function click(host: HTMLElement, text: string) {
    const button = [...host.querySelectorAll("button")].find((node) =>
      node.textContent?.trim() === text || node.getAttribute("aria-label") === text);
    if (!button) throw new Error(`missing host action: ${text}`);
    button.click();
  }

  it("emits distinct append and exact-index replace while keeping manual replace free", async () => {
    const { host, targets, changes } = await mount(gallery);
    click(host, "AI 添加图片");
    click(host, "重新创作第 2 张图片");
    click(host, "更换这张图片");
    expect(targets).toEqual([
      { operation: "appendGallery", role: "gallery" },
      { operation: "replaceGallery", role: "gallery", mediaIndex: 1, sourceAssetId: "101" },
    ]);
    expect(changes).toEqual([]);
  });

  it("keeps cover generation outside the original inline editor without changing the document", async () => {
    const { host, targets, changes } = await mount(article);
    click(host, "AI 创作封面");
    await nextTick();
    expect(targets).toEqual([
      { operation: "setCover", role: "cover", sourceAssetId: "101" },
    ]);
    expect(changes).toEqual([]);
  });
});
