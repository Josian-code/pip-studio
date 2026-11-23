import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h, nextTick, ref } from "vue";
import { createMemoryHistory, createRouter } from "vue-router";

import CreativeArticleDocument from "./CreativeArticleDocument.vue";
import type { ContentDocument } from "../api/content-revision.api";
import type { CreativeArticleWorkbenchActions } from "../model/creative-article-workbench";

const network = vi.hoisted(() => ({ unexpected: vi.fn(() => { throw new Error("Unexpected legacy request"); }) }));
vi.mock("@/shared/api/request", () => ({
  apiGet: network.unexpected, apiPostJson: network.unexpected, apiPostForm: network.unexpected,
  apiGetBlob: network.unexpected, apiStreamForm: network.unexpected, apiStreamJson: network.unexpected,
}));
vi.mock("@/features/material", async (importOriginal) => ({
  ...await importOriginal<typeof import("@/features/material")>(),
  getTemplateLibrary: vi.fn(async () => ({ articleTemplates: { items: [{ label: "原模板", previewKind: "system_theme", previewKey: "clean" }] } })),
  getTemplateAssetPack: vi.fn(async () => ({ pack: null })),
}));

const cleanup: Array<() => void> = [];
afterEach(() => { cleanup.splice(0).forEach((dispose) => dispose()); vi.clearAllMocks(); });
async function settle() { for (let index = 0; index < 5; index++) await nextTick(); }

async function mountDocument(schemaVersion: 2 | 3 = 2) {
  const value = ref<Extract<ContentDocument, { schemaVersion: 2 | 3 }>>({
    schemaVersion, contentType: "article", presentationSubtype: "richArticle", title: "原作品标题", summary: "", markdown: "", media: [],
    richText: { type: "doc", content: [{ type: "paragraph", content: [{ type: "text", text: "原作品正文" }] }] },
  });
  const readOnly = ref(false);
  const saving = ref(false);
  const actions: CreativeArticleWorkbenchActions = {
    save: vi.fn(async () => true), generate: vi.fn(), cancelGeneration: vi.fn(), back: vi.fn(), publish: vi.fn(),
    checkQuality: vi.fn(), humanize: vi.fn(), cancelReview: vi.fn(),
    editSelection: vi.fn(async () => undefined), editImage: vi.fn(async () => undefined),
  };
  const change = vi.fn((document: ContentDocument) => { value.value = document as typeof value.value; });
  const view = ref<InstanceType<typeof CreativeArticleDocument> | null>(null);
  const root = defineComponent({ setup: () => () => h(CreativeArticleDocument, {
    ref: view, document: value.value, workspaceId: "workspace-a", itemId: "42", readOnly: readOnly.value,
    saving: saving.value, actions, onChange: change,
  }) });
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/creation", component: root }] });
  await router.push("/creation?itemId=42");
  const element = document.createElement("div");
  document.body.append(element);
  const app = createApp(root).use(router);
  app.mount(element);
  cleanup.push(() => { app.unmount(); element.remove(); });
  await settle();
  const frame = element.querySelector("iframe")!;
  expect(frame).not.toBeNull();
  frame.dispatchEvent(new Event("load"));
  await settle();
  function editParagraph(text: string) {
    const paragraph = frame.contentDocument!.querySelector<HTMLElement>("[data-preview-source-index='0']")!;
    paragraph.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    paragraph.textContent = text;
    paragraph.dispatchEvent(new Event("input", { bubbles: true }));
  }
  return { value, actions, readOnly, saving, change, view, element, frame, editParagraph };
}

describe("CreativeArticleDocument original workbench integration", () => {
  it("mounts the complete workbench and carries title, iframe edits and template styling into the same neutral draft", async () => {
    const { value, actions, change, view, element, editParagraph } = await mountDocument();
    expect(element.querySelector(".writer-plan-result-panel")).not.toBeNull();
    expect(element.querySelector(".writer-components-result-panel")).not.toBeNull();
    expect(change).not.toHaveBeenCalled();
    const title = element.querySelector<HTMLInputElement>("input[aria-label='作品标题']")!;
    title.value = "修改原位置的标题";
    title.dispatchEvent(new Event("input", { bubbles: true }));
    await settle();
    expect(value.value.title).toBe("修改原位置的标题");
    editParagraph("尚未失焦的正文输入");
    const flushed = view.value!.flush();
    await settle();
    expect(flushed, element.textContent ?? "").toBe(true);
    await settle();
    expect(JSON.stringify(value.value.richText)).toContain("尚未失焦的正文输入");
    element.querySelector<HTMLButtonElement>(".asset-insert-btn")!.click();
    await settle();
    const styled = view.value!.flush();
    await settle();
    expect(styled, element.textContent ?? "").toBe(true);
    expect(JSON.stringify(value.value.richText)).toContain("尚未失焦的正文输入");
    expect(JSON.stringify(value.value.richText)).toContain("data-template-asset-id");
    element.querySelector<HTMLButtonElement>(".writer-save-draft-button")!.click();
    await settle();
    expect(actions.save).toHaveBeenCalledOnce();
    expect(network.unexpected).not.toHaveBeenCalled();
  });

  it("keeps original undo history across parent echoes and locks writes in readonly mode", async () => {
    const { value, actions, readOnly, saving, view, element, frame, editParagraph } = await mountDocument();
    editParagraph("第一轮修改");
    const flushed = view.value!.flush();
    await settle();
    expect(flushed, element.textContent ?? "").toBe(true);
    await settle();
    element.querySelector<HTMLButtonElement>(".asset-insert-btn")!.click();
    await settle();
    frame.contentDocument!.dispatchEvent(new KeyboardEvent("keydown", { key: "z", ctrlKey: true, bubbles: true }));
    await settle();
    expect(JSON.stringify(value.value.richText)).toContain("第一轮修改");
    expect(value.value.richText.content?.[0]?.attrs?.["data-template-asset-id"]).toBeNull();
    editParagraph("保存前最新输入");
    expect(view.value!.flush()).toBe(true);
    await settle();
    saving.value = true;
    await settle();
    expect(JSON.stringify(value.value.richText)).toContain("保存前最新输入");
    editParagraph("保存期间继续输入");
    expect(view.value!.flush()).toBe(true);
    await settle();
    expect(JSON.stringify(value.value.richText)).toContain("保存期间继续输入");
    saving.value = false;
    readOnly.value = true;
    await settle();
    const title = element.querySelector<HTMLInputElement>("input[aria-label='作品标题']")!;
    expect(title.readOnly).toBe(true);
    title.value = "不应写入";
    title.dispatchEvent(new Event("input", { bubbles: true }));
    element.querySelector<HTMLButtonElement>(".asset-insert-btn")?.click();
    await settle();
    expect(value.value.title).toBe("原作品标题");
    expect(actions.save).not.toHaveBeenCalled();
    expect(network.unexpected).not.toHaveBeenCalled();
  });

  it("opens supporting details on demand and keeps the original editor mounted", async () => {
    const { element, frame, actions } = await mountDocument();
    expect(element.querySelector(".writer-meta-card")).toBeNull();
    expect(element.querySelector(".writer-score-card")).toBeNull();
    const button = [...element.querySelectorAll<HTMLButtonElement>("button")]
      .find((item) => item.textContent?.includes("AI 味评分"))!;
    button.click();
    await settle();
    expect(document.querySelector("[role='dialog'] .writer-score-card")).not.toBeNull();
    expect(element.querySelector("iframe")).toBe(frame);
    expect(actions.checkQuality).not.toHaveBeenCalled();
    document.querySelector<HTMLButtonElement>("[aria-label='关闭抽屉']")!.click();
    await settle();
    [...element.querySelectorAll<HTMLButtonElement>("button")]
      .find((item) => item.textContent?.includes("创作条件"))!.click();
    await settle();
    expect(document.querySelector("[role='dialog'] .writer-meta-card")).not.toBeNull();
    expect(element.querySelector("iframe")).toBe(frame);
    expect(network.unexpected).not.toHaveBeenCalled();
  });

  it("moves cover actions to the next step and saves current text before platform preparation", async () => {
    const { element, frame, view, actions, value, editParagraph } = await mountDocument(3);
    expect(element.textContent).not.toContain("作品封面");
    editParagraph("打开下一步前尚未失焦的文字");
    await view.value!.openDelivery();
    await settle();
    expect(JSON.stringify(value.value.richText)).toContain("打开下一步前尚未失焦的文字");
    expect(element.querySelector("iframe")).toBe(frame);
    const dialog = document.querySelector<HTMLElement>("[role='dialog']")!;
    expect(dialog.textContent).toContain("封面与发送");
    expect(dialog.textContent).toContain("选择封面");
    expect(actions.publish).not.toHaveBeenCalled();
    const next = [...dialog.querySelectorAll<HTMLButtonElement>("button")]
      .find((item) => item.textContent?.includes("下一步：平台发送"))!;
    vi.mocked(actions.save).mockResolvedValueOnce(false);
    next.click();
    await settle();
    expect(actions.publish).not.toHaveBeenCalled();
    expect(document.querySelector("[role='dialog']")).not.toBeNull();
    next.click();
    await settle();
    expect(actions.save).toHaveBeenCalledTimes(2);
    expect(actions.publish).toHaveBeenCalledOnce();
    expect(network.unexpected).not.toHaveBeenCalled();
  });

});
