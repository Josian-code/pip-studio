import { afterEach, expect, it, vi } from "vitest";
import { ref } from "vue";
import type { ContentDocument } from "../api/content-revision.api";
import { workbenchTextSelection } from "./creative-article-workbench";
import { usePreviewAiActions } from "../wechat-article/engine/runtime/usePreviewEditingRuntime";
import { serializePreviewEditedNode } from "../wechat-article/lib/previewEditedNode";
import type { WriterWorkbenchHost } from "../wechat-article/engine/runtime/writerWorkbenchHost";

const { assist } = vi.hoisted(() => ({ assist: vi.fn<WriterWorkbenchHost["assist"]>() }));
vi.mock("../wechat-article/engine/runtime/writerWorkbenchHost", async (importOriginal) => ({
  ...await importOriginal<typeof import("../wechat-article/engine/runtime/writerWorkbenchHost")>(),
  useWriterWorkbenchHost: () => ({ readOnly: ref(false), saving: ref(false), assist }),
}));

afterEach(() => {
  window.getSelection()?.removeAllRanges();
  document.body.replaceChildren();
  vi.clearAllMocks();
});

function setup() {
  const text = "下班以后，我沿河骑完十二公里。";
  const html = "<p>" + text + "</p><p>" + text + "</p>";
  const doc: ContentDocument = {
    schemaVersion: 3, contentType: "article", presentationSubtype: null, title: "骑行",
    summary: "", markdown: "", media: [], richText: {type:"doc",content:[text,text].map(value => ({
      type:"paragraph",content:[{type:"text",text:value}],
    }))},
  };
  document.body.innerHTML = html;
  const target = document.querySelectorAll("p")[1]!;
  target.setAttribute("data-preview-source-index","1");
  const range = document.createRange();
  range.setStart(target.firstChild!,6);
  range.setEnd(target.firstChild!,15);
  const selection = window.getSelection()!;
  selection.removeAllRanges();
  selection.addRange(range);
  const notify = {warning:vi.fn(),error:vi.fn()};
  const state = {previewAiOpen:ref(false),previewAiLoading:ref(false),previewAiMode:ref(""),
    previewAiInstruction:ref(""),previewAiSelectedText:ref("")};
  const actions = usePreviewAiActions({stream:{markdown:html,articleTitle:"骑行",articleId:"123"},
    getInlineEditNode:() => target,isInlineEditEnabled:()=>true,notify,state});
  return {target,doc,state,actions,notify,text};
}

it("交接选区只带准确的原文和位置，重复文字不匹配到首段，编辑器不能直接写回助手输出", async () => {
  const {target,doc,state,actions,text} = setup();
  assist.mockResolvedValueOnce("未经采用的内容");
  expect(actions.openPreviewAi("assistant")).toBe(true);
  await vi.waitFor(() => expect(state.previewAiLoading.value).toBe(false));
  expect(assist).toHaveBeenCalledTimes(1);
  const req = assist.mock.calls[0]![0];
  expect(req).toMatchObject({ destination:"assistant", selectedText:"沿河骑完十二公里。", instruction:"",
    blockIndex:1, selectionStart:6, selectionEnd:15, contextBefore:"", contextAfter:"" });
  expect(workbenchTextSelection(doc,req.html,req.blockIndex,req.selectionStart,req.selectionEnd))
    .toEqual({path:[1,0],startOffset:6,endOffset:15,selectedText:req.selectedText});
  expect(target.textContent).toBe(text);
  expect(state.previewAiOpen.value).toBe(false);
});

it("光标、插入和失效选区不能当作替换请求，交接失败后保留润色要求", async () => {
  const {actions,state,notify,target} = setup();
  window.getSelection()?.collapseToEnd();
  expect(actions.openPreviewAi("assistant")).toBe(false);
  expect(actions.openPreviewAi("expand")).toBe(true);
  await actions.runPreviewAi("assistant");
  expect(assist).not.toHaveBeenCalled();
  const range = document.createRange();
  range.selectNodeContents(target);
  window.getSelection()?.removeAllRanges();
  window.getSelection()?.addRange(range);
  actions.openPreviewAi("polish");
  state.previewAiInstruction.value = "只修改语气";
  assist.mockResolvedValueOnce(false);
  await actions.runPreviewAi("assistant");
  expect(assist).toHaveBeenCalledWith(expect.objectContaining({destination:"assistant",instruction:"只修改语气"}));
  expect(state.previewAiOpen.value).toBe(true);
  target.textContent = "后来写的文字";
  await actions.runPreviewAi("assistant");
  expect(assist).toHaveBeenCalledTimes(1);
  expect(notify.warning).toHaveBeenCalled();
});

it("选区高亮不产生假修改，真实样式保留", () => {
  const {target,text} = setup();
  target.classList.add("is-preview-inline-editing");
  target.setAttribute("style", "");
  target.setAttribute("contenteditable","true");
  expect(serializePreviewEditedNode(target)).toBe("<p>" + text + "</p>");
  target.style.color = "red";
  expect(serializePreviewEditedNode(target)).toContain("color: red");
});
