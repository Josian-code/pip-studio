import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h, nextTick, provide, ref } from "vue";
import { createMemoryHistory, createRouter } from "vue-router";

import { useNewArticlePageRuntime } from "./useNewArticlePageRuntime";
import { usePreviewAiActions } from "./usePreviewEditingRuntime";
import { usePreviewImageActions } from "./usePreviewImageRuntime";
import { useTemplateAssetPreviewActions } from "./useTemplateAssetRuntime";
import WriterWorkbenchRouteView from "../../ui/WriterWorkbenchRouteView.vue";
import { renderHostedWorkbenchPreview, writerWorkbenchHostKey, type WriterWorkbenchDocument, type WriterWorkbenchHost } from "./writerWorkbenchHost";

const requests = vi.hoisted(() => ({ request: vi.fn(() => { throw new Error("Legacy API must not be called"); }) }));
vi.mock("@/shared/api/request", () => ({
  apiGet: requests.request,
  apiPostJson: requests.request,
  apiPostForm: requests.request,
  apiPutJson: requests.request,
  apiDelete: requests.request,
  apiRequest: requests.request,
  apiDownload: requests.request,
  apiGetBlob: requests.request,
  apiStreamForm: requests.request,
  apiStreamJson: requests.request,
}));

const cleanups: Array<() => void> = [];
afterEach(() => {
  cleanups.splice(0).forEach((cleanup) => cleanup());
  vi.clearAllMocks();
});

async function mountWorkbench() {
  const host = {
    document: ref<WriterWorkbenchDocument>({ itemId: "42", revision: "v1", title: "原工作台", html: "<p>第一段正文</p>", contentPlan: { coreThesis: "真实规划" } }),
    readOnly: ref(false), saving: ref(false), dirty: ref(false),
    changed: vi.fn(), save: vi.fn(async () => true),
    loadTemplates: vi.fn(async () => ({ articleTemplates: { items: [{ label: "模板", previewKind: "system_theme", previewKey: "clean" }] } })),
    loadTemplatePack: vi.fn(async () => ({ pack: null })),
    generate: vi.fn(), cancelGeneration: vi.fn(), back: vi.fn(), publish: vi.fn(), checkQuality: vi.fn(), humanize: vi.fn(), cancelReview: vi.fn(),
    assist: vi.fn(async () => null), generateImage: vi.fn(async () => null), uploadImage: vi.fn(async () => null),
  };
  const typedHost: WriterWorkbenchHost = host;
  let runtime!: ReturnType<typeof useNewArticlePageRuntime>;
  const child = defineComponent({ setup() { runtime = useNewArticlePageRuntime(); return () => h("div"); } });
  const root = defineComponent({ setup() { provide(writerWorkbenchHostKey, typedHost); return () => h(child); } });
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/creation", component: child }] });
  await router.push("/creation?itemId=42");
  const element = document.createElement("div");
  document.body.append(element);
  const app = createApp(root).use(router);
  app.mount(element);
  cleanups.push(() => { app.unmount(); element.remove(); });
  await nextTick();
  await nextTick();
  return { host, runtime };
}

function mountHostedAction<T>(host: WriterWorkbenchHost, factory: () => T): T {
  let actions!: T;
  const child = defineComponent({ setup() { actions = factory(); return () => h("div"); } });
  const root = defineComponent({ setup() { provide(writerWorkbenchHostKey, host); return () => h(child); } });
  const element = document.createElement("div");
  document.body.append(element);
  const app = createApp(root);
  app.mount(element);
  cleanups.push(() => { app.unmount(); element.remove(); });
  return actions;
}

describe("original writer workbench host", () => {
  it("loads the complete original runtime from the neutral host without the legacy APIs", async () => {
    const { host, runtime } = await mountWorkbench();
    expect(runtime.stream.articleId).toBe("42");
    expect(runtime.stream.markdown).toBe("<p>第一段正文</p>");
    expect(runtime.writerResultWorkbenchProps.value.planHighlights).toContainEqual({ label: "核心判断", value: "真实规划" });
    expect(host.loadTemplates).toHaveBeenCalledOnce();
    expect(host.changed).not.toHaveBeenCalled();
    expect(requests.request).not.toHaveBeenCalled();
  });

  it("keeps local edits until an external revision arrives and saves through the host", async () => {
    const { host, runtime } = await mountWorkbench();
    runtime.stream.markdown = "<p>继续编辑</p>";
    await nextTick();
    expect(host.changed).toHaveBeenLastCalledWith({ title: "原工作台", html: "<p>继续编辑</p>" });
    await runtime.writerResultWorkbenchEvents["save-draft"]?.();
    expect(host.save).toHaveBeenCalledWith({ title: "原工作台", html: "<p>继续编辑</p>" });
    host.document.value = { ...host.document.value, title: "未换版本" };
    await nextTick();
    expect(runtime.stream.markdown).toBe("<p>继续编辑</p>");
    host.document.value = { ...host.document.value, revision: "v2", html: "<p>外部采用版本</p>" };
    await nextTick();
    expect(runtime.stream.markdown).toBe("<p>外部采用版本</p>");
    expect(requests.request).not.toHaveBeenCalled();
  });

  it("locks readonly drafts while allowing continued editing during a save", async () => {
    const { host, runtime } = await mountWorkbench();
    host.readOnly.value = true;
    await nextTick();
    expect(runtime.writerResultWorkbenchProps.value.inlineEditEnabled).toBe(false);
    await runtime.writerResultWorkbenchEvents["save-draft"]?.();
    expect(host.save).not.toHaveBeenCalled();
    host.readOnly.value = false;
    host.saving.value = true;
    await nextTick();
    expect(runtime.writerResultWorkbenchProps.value.inlineEditEnabled).toBe(true);
    expect(runtime.writerResultWorkbenchProps.value.saveDisabled).toBe(true);
  });

  it("indexes the original logical blocks without replacing styles or body headings", () => {
    const html = renderHostedWorkbenchPreview('<h1>正文标题</h1><section data-template-asset-id="one"><p style="color:red">正文</p></section><p><img src="blob:image"></p>', "标题");
    const doc = new DOMParser().parseFromString(html, "text/html");
    expect(Array.from(doc.querySelectorAll("[data-preview-source-index]")).map((node) => node.tagName)).toEqual(["H1", "SECTION", "P"]);
    expect(doc.querySelector("article > h1:first-child")).toBeNull();
    expect(doc.querySelector("p[style]")?.getAttribute("style")).toBe("color:red");
    expect(doc.querySelector("img")?.getAttribute("src")).toBe("blob:image");
  });

  it("updates the original score panel from host job results and preserves review controls", async () => {
    const { host, runtime } = await mountWorkbench();
    await runtime.writerScoreCardEvents["refresh-quality"]();
    expect(host.checkQuality).toHaveBeenCalledWith({ aiTasteMode: "deep" });
    host.document.value = { ...host.document.value, qualityChecking: true };
    await nextTick();
    expect(runtime.writerScoreCardProps.value.qualityChecking).toBe(true);
    expect(runtime.writerScoreCardProps.value.humanizeDisabled).toBe(true);
    runtime.writerScoreCardEvents["cancel-quality"]?.();
    expect(host.cancelReview).toHaveBeenCalledOnce();
    runtime.stream.markdown = "<p>父工作区保存后的最新正文</p>";
    await nextTick();
    host.document.value = { ...host.document.value, qualityChecking: false,
      quality: { compositeScore: 23, scoreSource: "llm_primary", paragraphs: [{ index: 0, score: 23 }],
        distribution: { human: 70, suspect: 20, ai: 10 }, llmDetection: { mode: "deep" } } };
    await nextTick();
    expect(runtime.writerScoreCardProps.value.compositeScore).toBe(23);
    expect(runtime.writerScoreCardProps.value.hasScore).toBe(true);
    expect(runtime.writerScoreCardProps.value.paragraphs).toHaveLength(1);
    runtime.writerScoreCardEvents.reduce?.({ key: "deep" });
    await nextTick();
    expect(host.humanize).toHaveBeenCalledWith({ aiTasteMode: "deep", reduceAiTier: "deep" });
    host.document.value = { ...host.document.value, quality: null, humanizing: true };
    await nextTick();
    expect(runtime.writerScoreCardProps.value.humanizing).toBe(true);
    expect(runtime.writerScoreCardProps.value.hasScore).toBe(false);
    runtime.writerScoreCardEvents["cancel-reduce"]?.();
    expect(host.cancelReview).toHaveBeenCalledTimes(2);
    expect(requests.request).not.toHaveBeenCalled();
  });

  it("replaces only the chosen nested paragraph and protects existing images from text components", () => {
    const stream = { markdown: "<section><p>保留第一段</p><p>只更换第二段</p></section>", contentFormat: "html" };
    let selected = 1;
    const warning = vi.fn();
    const actions = useTemplateAssetPreviewActions({
      stream, isEditorReady: () => true, capturePreviewInsertTargetIndex: () => selected,
      activePreviewDeleteBlockCount: () => 1, clearPreviewDropIndicator: vi.fn(),
      clearInlinePreviewEditing: vi.fn(), commitInlinePreviewEdit: vi.fn(),
      rememberPreviewHistoryBaseline: vi.fn(), setInlineCommitLockUntil: vi.fn(),
      setActivePreviewBlock: vi.fn(), setShouldAutoScroll: vi.fn(), schedulePreviewRefresh: vi.fn(),
      schedulePreviewRefreshAfterInlineCommit: vi.fn(), applyActivePreviewBlock: vi.fn(),
      syncPreviewToEditorPosition: vi.fn(), getStreamEditorScrollMetrics: vi.fn(),
      notify: { info: vi.fn(), success: vi.fn(), warning },
    });
    const component = { id: "body", normalized_html: '<p style="color:#1677ff">示例</p>', component_type: "paragraph_block" };
    actions.insertTemplateAssetComponent(component);
    const root = new DOMParser().parseFromString(stream.markdown, "text/html");
    expect([...root.querySelectorAll("p")].map((paragraph) => paragraph.textContent)).toEqual(["保留第一段", "只更换第二段"]);
    expect(root.querySelectorAll("[data-template-asset-id]")).toHaveLength(1);
    stream.markdown = '<section data-template-asset-id="image"><p>保留图文</p><p><img src="blob:image"></p></section>';
    const original = stream.markdown;
    selected = 0;
    actions.insertTemplateAssetComponent(component);
    expect(stream.markdown).toBe(original);
    expect(warning).toHaveBeenCalledOnce();
  });

  it("passes the exact original selection to neutral AI and does not call the retired assist endpoint", async () => {
    const { host } = await mountWorkbench();
    const paragraph = document.createElement("p");
    paragraph.dataset["previewSourceIndex"] = "2";
    paragraph.textContent = "同词同词";
    document.body.append(paragraph);
    cleanups.push(() => paragraph.remove());
    const range = document.createRange();
    range.setStart(paragraph.firstChild!, 2);
    range.setEnd(paragraph.firstChild!, 4);
    window.getSelection()!.removeAllRanges();
    window.getSelection()!.addRange(range);
    const actions = mountHostedAction(host, () => usePreviewAiActions({
      stream: { articleId: "42", articleTitle: "标题", markdown: "<p>同词同词</p>", contentFormat: "html" },
      getInlineEditNode: () => paragraph,
      isInlineEditEnabled: () => true,
    }));
    actions.openPreviewAi("polish");
    await actions.runPreviewAi();
    expect(host.assist).toHaveBeenCalledWith(expect.objectContaining({
      selectedText: "同词", blockIndex: 2, blockText: "同词同词", selectionStart: 2, selectionEnd: 4,
    }));
    expect(paragraph.textContent).toBe("同词同词");
    expect(requests.request).not.toHaveBeenCalled();
  });

  it("hands image generation to neutral confirmation without falling back to the retired image API", async () => {
    const { host } = await mountWorkbench();
    const insert = vi.fn(() => true);
    const open = ref(true);
    const actions = mountHostedAction(host, () => usePreviewImageActions({
      stream: { articleId: "42", markdown: "<p>正文</p>" },
      state: {
        previewImageAlt: ref("正文配图"), previewImageFileInput: ref(null), previewImageLoading: ref(false),
        previewImageOpen: open, previewImagePreviewName: ref(""), previewImagePreviewUrl: ref(""),
        previewImagePrompt: ref("生成配图"), previewImageUploading: ref(false),
      },
      insertPreviewImageByUrl: insert,
      notify: { error: vi.fn(), success: vi.fn(), warning: vi.fn() },
    }));
    await actions.generatePreviewAiImage();
    expect(host.generateImage).toHaveBeenCalledWith({ prompt: "生成配图", alt: "正文配图", purpose: "insert" });
    expect(open.value).toBe(false);
    expect(insert).not.toHaveBeenCalled();
    expect(requests.request).not.toHaveBeenCalled();
  });

  it("mounts the original three-panel view and commits editing from its real iframe", async () => {
    const { host } = await mountWorkbench();
    const workbench = ref<InstanceType<typeof WriterWorkbenchRouteView> | null>(null);
    const root = defineComponent({
      setup() {
        provide(writerWorkbenchHostKey, host);
        return () => h(WriterWorkbenchRouteView, { ref: workbench, hideStreamSteps: true });
      },
    });
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/creation", component: root }] });
    await router.push("/creation?itemId=42");
    const element = document.createElement("div");
    document.body.append(element);
    const app = createApp(root).use(router);
    app.mount(element);
    cleanups.push(() => { app.unmount(); element.remove(); });
    await nextTick();
    await nextTick();
    const frame = element.querySelector("iframe")!;
    expect(frame).not.toBeNull();
    frame.dispatchEvent(new Event("load"));
    await nextTick();
    expect(element.querySelector(".writer-plan-result-panel")).not.toBeNull();
    expect(element.querySelector(".writer-components-result-panel")).not.toBeNull();
    const paragraph = frame.contentDocument!.querySelector<HTMLElement>("p[data-preview-source-index='0']")!;
    expect(paragraph).not.toBeNull();
    paragraph.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    await nextTick();
    expect(paragraph.getAttribute("contenteditable")).toBe("true");
    paragraph.textContent = "直接在原编辑器输入";
    paragraph.dispatchEvent(new Event("input", { bubbles: true }));
    const draft = workbench.value!.readDraft();
    expect(draft.html).toContain("直接在原编辑器输入");
    const insertComponent = element.querySelector<HTMLButtonElement>(".asset-insert-btn")!;
    expect(insertComponent).not.toBeNull();
    insertComponent.click();
    await nextTick();
    const templated = workbench.value!.readDraft();
    expect(templated.html).toContain("data-template-asset-id");
    expect(templated.html).toContain("直接在原编辑器输入");
    frame.contentDocument!.dispatchEvent(new KeyboardEvent("keydown", { key: "z", ctrlKey: true, bubbles: true }));
    await nextTick();
    expect(workbench.value!.readDraft().html).toBe(draft.html);
    host.document.value = { ...host.document.value, revision: "blank", html: "", contentPlan: null };
    await nextTick();
    await nextTick();
    const blank = frame.contentDocument!.querySelector<HTMLElement>("p[data-preview-source-index='0']")!;
    expect(blank).not.toBeNull();
    const sidebar = element.querySelector(".writer-plan-result-panel")!;
    expect(sidebar.textContent).toContain("开始写作后");
    blank.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    await nextTick();
    expect(blank.getAttribute("contenteditable")).toBe("true");
    blank.textContent = "从空白开始输入";
    blank.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect(sidebar.textContent).toContain("从空白开始输入");
    expect(sidebar.textContent).not.toContain("开始写作后");
    blank.innerHTML = "<h2>第一节</h2><h3>细节</h3>";
    blank.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect([...sidebar.querySelectorAll("li strong")].map(node => node.textContent)).toEqual(["第一节", "细节"]);
    blank.innerHTML = "<h2>更新标题</h2>";
    blank.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect([...sidebar.querySelectorAll("li strong")].map(node => node.textContent)).toEqual(["更新标题"]);
    blank.innerHTML = "<br>";
    blank.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect(sidebar.textContent).toContain("开始写作后");
    blank.textContent = "从空白开始输入";
    expect(workbench.value!.readDraft().html).toContain("从空白开始输入");
    expect(requests.request).not.toHaveBeenCalled();
  });
});
