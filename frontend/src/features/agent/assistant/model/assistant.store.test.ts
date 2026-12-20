import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, h, nextTick, type App } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { prepareContentEdit, adoptContentEdit, type ContentEdit, type ContentRevisionWorkspace } from "@/features/content/creation/api";
import { useAssistantStore } from "./assistant.store";
import { actionPath } from "../lib/actions";
import * as api from "../api";
import type { SendPayload, Session, Target, Turn } from "../api";
import DashboardHeroComposer from "../../../operation/dashboard/ui/DashboardHeroComposer.vue";
import AppAssistantPanel from "@/app/layouts/components/AppAssistantPanel.vue";
import { PROMPT_SUGGESTIONS } from "../../../operation/dashboard/config";

vi.mock("vue-router", () => ({ useRouter: () => ({ push: vi.fn() }) }));
vi.mock("@/features/content/creation/api", () => ({
  prepareContentEdit: vi.fn(), recoverContentEdit: vi.fn(), adoptContentEdit: vi.fn(),
}));
vi.mock("@/shared/lib/notification", () => ({ appMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn() } }));
vi.mock("../api", () => ({
  pairDevice: vi.fn(), updateDevice: vi.fn(), getProviders: vi.fn(), listConversations: vi.fn(), getAssistantHistory: vi.fn(),
  quoteChat: vi.fn(), streamAssistant: vi.fn(), getTurn: vi.fn(), stopTurn: vi.fn(), savePreference: vi.fn(), clearAssistantHistory: vi.fn(),
}));

const local: Target = {provider:"codex",deviceId:"1234567890123456789"};
const platform: Target = {provider:"agentscope",deviceId:null};
const empty: Session = {title:"新对话", sessionId:null, target:platform, version:0, updatedAt:"", status:""};
const saved: Session = {...empty,sessionId:"992123456789012345"};
const permissions = ["content.read","content.write"];
const turn = (payload: SendPayload, status = "completed"): Turn => ({
  id:"30",requestId:payload.requestId, userMessage:payload.message,status, assistantText:"已完成",
  cards:[],references:[],target:payload.target,shortcut:payload.shortcut,
});
const proposal: api.ChatQuote = {source:"workspace",model:"my-model",configuration:"config1",hash:"abc",
  planner:"",maximumCalls:1,maximumUnits:"",notice:"",context:"近期对话"};
const available = {installed:true, platformModel:"my-model", platformSource:"workspace", devices:[{
  deviceId:local.deviceId!,name:"我的电脑",status:"paired",online:true,expiresAt:2000000000000, refreshing:false,
  agents:[{ provider:"codex", status:"ready", version:"1.0.1" }],
}]} satisfies api.Providers;
const sent = vi.mocked(api.streamAssistant);
const detect = vi.mocked(api.getProviders);
let root: HTMLElement;
let app: App | undefined;
let pinia: ReturnType<typeof createPinia>;
let store: ReturnType<typeof useAssistantStore>;

async function mount(home: boolean) {
  app?.unmount();
  app = createApp(() => home ? h(DashboardHeroComposer, {promptSuggestions:PROMPT_SUGGESTIONS}) :
    h(AppAssistantPanel, {open:true}));
  app.use(pinia);
  app.mount(root);
  await nextTick();
}
function enter(el: HTMLTextAreaElement, init: KeyboardEventInit = {}) {
  el.dispatchEvent(new KeyboardEvent("keydown",{key:"Enter",bubbles:true,cancelable:true,...init}));
}
function type(el: HTMLTextAreaElement,text: string) {
  el.value = text;
  el.dispatchEvent(new Event("input",{bubbles:true}));
}

describe("首页与智能助手共享一段对话", () => {
  beforeEach(async () => {
    vi.resetAllMocks();
    root = document.createElement("div");
    document.body.appendChild(root);
    pinia = createPinia();
    setActivePinia(pinia);
    store = useAssistantStore();
    detect.mockImplementation(async () => structuredClone(available));
    vi.mocked(api.quoteChat).mockResolvedValue(proposal);
    vi.mocked(api.listConversations).mockResolvedValue({items:[],preference:empty,hasMore:false});
    vi.mocked(api.getAssistantHistory).mockResolvedValue({items:[],session:saved,hasMore:false});
    sent.mockImplementation(async (payload,options) => {
      options.onEvent?.({type:"accepted",session:{ ...saved, target:payload.rememberTarget ? payload.target : platform }});
      options.onEvent?.({type:"turn",item:turn(payload)});
    });
    await store.bind("51","410",permissions);
  });
  afterEach(async () => {
    app?.unmount();
    app = undefined;
    root.remove();
    await store.bind("","",[]);
  });

  it("首页五个提问只填入，插入已有文字，切页后中文选词与换行都不误发",async () => {
    await mount(true);
    const pills = root.querySelectorAll<HTMLButtonElement>(".suggestion-pill");
    expect(pills).toHaveLength(5);
    for (const [index, key] of ["ideas","trending","drafts","morning","pending"].entries()) {
      store.active.draft = "";
      pills[index]!.click();
      expect(store.active.shortcut?.key).toBe(key);
    }
    const home = root.querySelector("textarea")!;
    type(home,"前后");
    home.setSelectionRange(1,1);
    pills[2]!.click();
    await nextTick();
    expect(store.active.draft).toBe("前" + PROMPT_SUGGESTIONS[2]!.text + "后");
    expect(store.active.shortcut).toBeNull();
    await mount(false);
    const panel = root.querySelector("textarea")!;
    expect(panel.value).toBe(store.active.draft);
    enter(panel,{isComposing:true});
    enter(panel,{shiftKey:true});
    expect(sent).not.toHaveBeenCalled();
    enter(panel);
    await vi.waitFor(() => expect(store.preview?.model).toMatchObject(proposal));
    await store.confirm();
    await vi.waitFor(() => expect(store.active.turns.at(-1)?.status).toBe("completed"));
    expect(sent).toHaveBeenCalledTimes(1);
    await mount(true);
    expect(root.textContent).toContain("已完成");
    expect(root.querySelectorAll("textarea")).toHaveLength(1);
  });

  it("选择面板分别标明仅本次、本对话和个人默认，浏览选项不会更改当前目标", async () => {
    await store.choose(local,"once");
    await mount(true);
    root.querySelector<HTMLButtonElement>('[aria-label="选择执行器"]')!.click();
    const chosen = () => document.querySelector('[role="dialog"] .chosen')?.textContent;
    await vi.waitFor(() => expect(chosen()).toContain("Codex"));
    expect(document.querySelector('.pip-scopes [aria-pressed="true"]')?.textContent).toBe("仅本次");
    const scopes = document.querySelectorAll<HTMLButtonElement>(".pip-scopes button");
    scopes[0]!.click();
    await nextTick();
    expect(chosen()).toContain("AgentScope");
    scopes[2]!.click();
    await nextTick();
    expect(chosen()).toContain("AgentScope");
    expect(store.current).toEqual(local);
    expect(api.savePreference).not.toHaveBeenCalled();
    expect(sent).not.toHaveBeenCalled();
  });

  it("网页没有已配对电脑时显示下载说明，生成配对码不包含草稿或模型配置", async () => {
    detect.mockResolvedValue({...available,devices:[]});
    vi.mocked(api.pairDevice).mockResolvedValue({deviceId:"27",code:"A".repeat(24),expiresAt:Date.now()+300000});
    await mount(true);
    store.fill("这段草稿只留在网页");
    root.querySelector<HTMLButtonElement>('[aria-label="选择执行器"]')!.click();
    const dialog = () => document.querySelector('[role="dialog"]');
    await vi.waitFor(() => expect(dialog()?.textContent).toContain("还没有连接电脑"));
    expect(dialog()?.querySelector("a[download]")?.getAttribute("href")).toMatch(/assets\/connector\/pip-connector\.mjs$/);
    const button = [...dialog()!.querySelectorAll("button")].find(item => item.textContent?.trim() === "生成配对码");
    button!.click();
    await vi.waitFor(() => expect(dialog()?.textContent).toContain("A".repeat(24)));
    expect(api.pairDevice).toHaveBeenCalledExactlyOnceWith("410");
    expect(store.active.draft).toBe("这段草稿只留在网页");
    expect(api.quoteChat).not.toHaveBeenCalled();
    expect(sent).not.toHaveBeenCalled();
  });

  it("粘贴超过引用余量时给出差额，保留内容供修改，再确认才加入草稿", async () => {
    await mount(true);
    const work = {kind:"work", id:"1", label:"稿件", text:"文".repeat(23998)} as const;
    expect(store.cite(work)).toBe(true);
    expect(store.cite({...work,text:"新的摘要"})).toBe(false);
    expect(store.active.refs[0]?.text).toBe(work.text);
    root.querySelector<HTMLButtonElement>('[aria-label="添加引用"]')!.click();
    const field = () => document.querySelector<HTMLTextAreaElement>('textarea[aria-label="文字摘录"]');
    const add = () => [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] button')]
      .find(b => b.textContent?.trim() === "引用这段文字");
    await vi.waitFor(() => expect(field()).toBeTruthy());
    type(field()!,"要保留的文字");
    await nextTick();
    expect(add()?.disabled).toBe(true);
    expect(document.querySelector('[role="dialog"] [role="alert"]')?.textContent).toContain("超出 4 字");
    add()!.click();
    expect(field()?.value).toBe("要保留的文字");
    expect(store.active.refs).toHaveLength(1);
    type(field()!,"摘录");
    await nextTick();
    add()!.click();
    await vi.waitFor(() => expect(store.active.refs[1]?.text).toBe("摘录"));
    expect(store.referenceRoom).toBe(0);
    expect(sent).not.toHaveBeenCalled();
  });

  it("卡片的继续改会追加到已有输入，超出上限时保留原文", () => {
    store.fill("保留关键数字");
    store.appendInstruction("继续优化《回家的路》");
    expect(store.active.draft).toBe("保留关键数字\n继续优化《回家的路》");
    const previous = "文".repeat(8000);
    store.fill(previous);
    store.appendInstruction("继续优化");
    expect(store.active.draft).toBe(previous);
    expect(sent).not.toHaveBeenCalled();
  });

  it("仅本次选择不被平台快捷查询消耗，预览时变更引用会阻止发送",async () => {
    await store.choose(local,"once");
    store.fill("继续最近草稿","drafts");
    await store.prepare();
    expect(store.current).toEqual(local);
    expect(store.active.turns[0]?.shortcut).toBe("drafts");
    expect(api.quoteChat).not.toHaveBeenCalled();
    store.fill("帮我改写");
    store.cite({kind:"excerpt",id:"1",label:"导语",text:"原始导语"});
    await store.prepare();
    expect(store.preview?.payload.contextRefs[0]?.text).toBe("原始导语");
    store.active.refs = [];
    await store.confirm();
    expect(sent).toHaveBeenCalledTimes(1);
    await store.prepare();
    expect(store.preview?.label).toContain("我的电脑");
    await store.confirm();
    expect(sent).toHaveBeenLastCalledWith(expect.objectContaining({confirmed:true,target:local,rememberTarget:false}),expect.anything());
    expect(store.current).toEqual(platform);
    expect(api.quoteChat).not.toHaveBeenCalled();
  });

  it("本机离线时保留要求，不改为平台，保留多个未提交对话并在换空间后清空",async () => {
    await store.choose(local,"session");
    detect.mockResolvedValue({...available,devices:[]});
    store.fill("第一篇");
    await store.prepare();
    expect(store.active.error).toContain("电脑");
    expect(store.active.draft).toBe("第一篇");
    expect(store.current).toEqual(local);
    expect(sent).not.toHaveBeenCalled();
    store.blank();
    store.fill("第二篇");
    store.blank();
    expect(store.drafts).toHaveLength(2);
    store.resumeDraft(store.drafts[1]!);
    expect(store.active.draft).toBe("第一篇");
    await store.bind("51","411",permissions);
    expect(store.active.draft).toBe("");
    expect(store.current).toEqual(platform);
    expect(store.drafts).toHaveLength(0);
  });

  it("网络中断先按原键核对，确认未查到才允许以同一个编号再次发送",async () => {
    sent.mockRejectedValueOnce(new Error("中断"));
    vi.mocked(api.getTurn).mockRejectedValueOnce(Object.assign(new Error("未找到"),{code:19003}));
    store.fill("保留这句话");
    await store.prepare();
    await store.confirm();
    const requestId = sent.mock.calls[0]![0].requestId;
    expect(store.active.draft).toBe("保留这句话");
    expect(store.active.canRetry).toBe(true);
    expect(api.getTurn).toHaveBeenCalledWith("410",requestId);
    await store.prepare();
    expect(sent.mock.calls[1]![0].requestId).toBe(requestId);
    expect(store.active.draft).toBe("");
    expect(sent.mock.calls[1]![0]).toEqual(sent.mock.calls[0]![0]);
    expect(api.quoteChat).toHaveBeenCalledOnce();
    expect(store.active.session.sessionId).toBe(saved.sessionId);
  });

  it("首轮回执丢失后从原请求恢复到正确会话，无需新建或再次执行",async () => {
    sent.mockRejectedValueOnce(new Error("中断"));
    vi.mocked(api.getTurn).mockImplementationOnce(async () => ({
      ...turn(sent.mock.calls[0]![0]), sessionId:saved.sessionId!,
    }));
    store.fill("初次提问");
    await store.prepare();
    await store.confirm();
    expect(sent.mock.calls[0]![0].sessionId).toBeNull();
    expect(store.active.session.sessionId).toBe(saved.sessionId);
    expect(store.active.draft).toBe("");
    expect(store.active.turns[0]?.assistantText).toBe("已完成");
    expect(sent).toHaveBeenCalledOnce();
  });

  it("空白对话改用仅本次后，回执恢复原本的对话偏好，立即续问使用最新版本", async () => {
    await store.choose(local,"session");
    await store.choose(platform,"once");
    sent.mockRejectedValueOnce(new Error("流断开"));
    vi.mocked(api.getTurn).mockImplementationOnce(async () => ({
      ...turn(sent.mock.calls[0]![0]),sessionId:saved.sessionId!,
      session:{ ...saved,target:local,version:2,status:"completed" },
    }));
    store.fill("临时用一次平台模型");
    await store.prepare();
    await store.confirm();
    expect(sent.mock.calls[0]![0]).toMatchObject({initialTarget:local,target:platform,rememberTarget:false});
    expect(store.current).toEqual(local);
    expect(store.active.session.version).toBe(2);
    expect(api.getAssistantHistory).not.toHaveBeenCalled();
    store.fill("换回原助手");
    await store.prepare();
    expect(store.preview?.payload).toMatchObject({sessionId:saved.sessionId,target:local,sessionVersion:2});
    expect(store.preview?.payload.initialTarget).toBeUndefined();
  });

  it("恢复中编辑的下一条草稿会保留，并发点击不能重复提交",async () => {
    sent.mockRejectedValueOnce(new Error("未收到回执"));
    let resolve: (row: Turn) => void = () => {};
    vi.mocked(api.getTurn).mockImplementationOnce(() => new Promise(done => { resolve = done; }));
    store.fill("第一条");
    await store.prepare();
    const accepting = store.confirm();
    await vi.waitFor(() => expect(api.getTurn).toHaveBeenCalledOnce());
    store.fill("下一条");
    await store.prepare();
    await store.check();
    expect(api.getTurn).toHaveBeenCalledOnce();
    resolve({...turn(sent.mock.calls[0]![0]),sessionId:saved.sessionId!,session:{...saved,version:2}});
    await accepting;
    expect(store.active.draft).toBe("下一条");
    expect(store.active.turns).toHaveLength(1);
    expect(sent).toHaveBeenCalledOnce();
  });

  it("已清除对话不会被早先取得的列表重新带回",async () => {
    await store.open(saved);
    let resolve: () => void = () => {};
    vi.mocked(api.listConversations).mockImplementationOnce(() => new Promise(done => {
      resolve = () => done({items:[saved],preference:empty,hasMore:false});
    }));
    const listing = store.list();
    await store.clear();
    resolve();
    await listing;
    expect(store.conversations).toHaveLength(0);
    expect(store.active.session.sessionId).toBeNull();
  });

  it("工作稿与旧文章和账号配置分别走正确的入口",() => {
    const id = "9154321098765432101";
    expect(actionPath({label:"打开作品",actionKey:"editWork",contentItemId:id})).toBe("/creation?itemId=" + id);
    expect(actionPath({label:"打开作品",actionKey:"editWork",articleId:id})).toBe("");
    expect(actionPath({label:"打开作品",actionKey:"editWork",contentItemId:"42&launchMode=general"})).toBe("");
    expect(actionPath({label:"检查授权",actionKey:"openAccounts"})).toBe("/settings?section=accounts");
  });

  it("托管模型每轮确认上限，取消和改动输入都不会创建会话或发送", async () => {
    vi.mocked(api.quoteChat).mockResolvedValue({...proposal,source:"managed",maximumUnits:"12",maximumCalls:2});
    store.fill("给我一段开头");
    await store.prepare();
    expect(store.preview?.model?.maximumUnits).toBe("12");
    expect(sent).not.toHaveBeenCalled();
    store.preview = null;
    expect(store.active.draft).toBe("给我一段开头");
    await store.prepare();
    store.active.draft += "，50 字以内";
    await store.confirm();
    expect(store.active.session.sessionId).toBeNull();
    await store.prepare();
    await store.confirm();
    expect(sent).toHaveBeenCalledWith(expect.objectContaining({confirmedQuote:"abc",confirmed:true}),expect.anything());
    store.fill("再来一版");
    await store.prepare();
    expect(store.preview).toMatchObject({model:{source:"managed"}});
    expect(sent).toHaveBeenCalledTimes(1);
  });

  it("刷新平台模型来源保留当前本机选择和会话草稿，不触发发送", async () => {
    await mount(true);
    expect(root.querySelector(".pip-write .pip-source")?.textContent).toContain("my-model · 我的配置");
    store.fill("保留未发草稿");
    await store.choose(local,"once");
    detect.mockResolvedValueOnce({...available, platformModel:"新平台模型", platformSource:"managed"});
    await store.detect();
    await nextTick();
    expect(store.current).toEqual(local);
    expect(root.querySelector(".pip-write .pip-source")?.textContent).toContain("本机默认模型");
    expect(store.active.draft).toBe("保留未发草稿");
    await store.choose(platform, "session");
    await nextTick();
    expect(root.querySelector(".pip-write .pip-source")?.textContent).toContain("新平台模型 · 平台托管");
    expect(api.savePreference).not.toHaveBeenCalled();
    expect(api.quoteChat).not.toHaveBeenCalled();
    expect(sent).not.toHaveBeenCalled();
  });

  it("自带配置首轮确认，随后沿用同一个配置，变更模型后重新确认",async () => {
    store.fill("写一个开头");
    await store.prepare();
    await store.confirm();
    store.fill("再短一点");
    await store.prepare();
    expect(sent).toHaveBeenCalledTimes(2);
    vi.mocked(api.quoteChat).mockResolvedValueOnce({...proposal,configuration:"config2",model:"next"});
    store.fill("修改一下");
    await store.prepare();
    expect(store.preview?.model?.model).toBe("next");
    expect(sent).toHaveBeenCalledTimes(2);
  });

  it("从正文交接会保留未发要求，不能覆盖旧选区、挤掉已有引用或截断过长内容", () => {
    const selection: api.Selection = {contentItemId:"27",contentBodyId:"41",expectedBodyHash:"base",
      expectedItemVersion:"5",expectedBodyVersion:"4",path:[2,0],startOffset:0,endOffset:2,selectedText:"原文"};
    store.fill("保留里程");
    expect(store.edit(selection,"改成提问")).toBe(true);
    expect(store.active.draft).toBe("保留里程\n改成提问");
    expect(store.edit({...selection,selectedText:"另一处"},"")).toBe(false);
    expect(store.active.selection).toEqual(selection);
    store.removeSelection();
    store.cite({kind:"excerpt",label:"引用",id:"1",text:"参考"});
    expect(store.edit(selection,"补充例子")).toBe(false);
    expect(store.active.refs).toHaveLength(1);
    store.active.refs = [];
    store.fill("好".repeat(1000));
    expect(store.edit(selection,"再试试")).toBe(false);
    expect(store.active.draft).toHaveLength(1000);
    expect(store.active.selection).toBeUndefined();
    expect(store.edit(selection,"")).toBe(true);
    expect(sent).not.toHaveBeenCalled();
    expect(prepareContentEdit).not.toHaveBeenCalled();
  });

  it("切换到本机继续修改时只带选区和候选，回到平台重新准备原候选，并且未经采用不写入", async () => {
    const selection: api.Selection = { contentItemId:"27",contentBodyId:"41", expectedBodyHash:"base",
      expectedItemVersion:"5",expectedBodyVersion:"4",path:[2,0],startOffset:0,endOffset:2,selectedText:"原文" };
    const card: api.AssistantCard = { kind:"edit", candidateId:"129",replacement:"第一版候选", original:"原文",
      selection,contentItemId:"27",baseBodyId:"41",baseBodyHash:"base",documentHash:"doc",baseItemVersion:"5" };
    const host = { contentItemId:"27",ready:vi.fn().mockReturnValue(true), lock:vi.fn(), apply:vi.fn() };
    store.connectEditor(host);
    await store.choose(local,"once");
    store.fill("沿用第一版，把第一句改成提问");
    store.continueEdit(card);
    await store.prepare();
    expect(store.preview?.payload).toMatchObject({selection, target:local, contextRefs:[
      {kind:"candidate",id:"129",text:"第一版候选"},
    ]});
    expect(prepareContentEdit).not.toHaveBeenCalled();
    await store.confirm();
    expect(sent).toHaveBeenCalledTimes(1);
    expect(store.current).toEqual(platform);
    store.continueEdit(card);
    store.removeSelection();
    expect(store.active.refs).toHaveLength(0);
    store.continueEdit(card);
    vi.mocked(prepareContentEdit).mockResolvedValueOnce({commandId:"91",scopeHash:"h"} as ContentEdit);
    await store.prepare();
    expect(prepareContentEdit).toHaveBeenCalledWith(expect.objectContaining({previousCandidateId:"129",...selection}));
    expect(store.preview?.payload).toMatchObject({editCommandId:"91",editScopeHash:"h",target:platform});
    await store.confirm();
    expect(adoptContentEdit).not.toHaveBeenCalled();
    host.ready.mockReturnValueOnce(false);
    await store.adopt(card);
    expect(adoptContentEdit).not.toHaveBeenCalled();
    const accepted = {} as ContentRevisionWorkspace;
    vi.mocked(adoptContentEdit).mockResolvedValueOnce(accepted);
    await store.adopt(card);
    expect(host.lock.mock.calls).toEqual([[true],[false]]);
    expect(host.apply).toHaveBeenCalledWith(accepted);
    expect(card.adopted).toBe(true);
    await store.adopt(card);
    expect(adoptContentEdit).toHaveBeenCalledOnce();
    expect(adoptContentEdit).toHaveBeenCalledWith({ workspaceId:"410", candidateId:"129",
      expectedDocumentHash:"doc", expectedItemVersion:"5" });
  });

  it("桌面端切换账号时暂停旧工作进程，不让普通浏览器探测本机",async () => {
    const postMessage = vi.fn().mockResolvedValue(true);
    vi.stubGlobal("webkit",{messageHandlers:{pipAssistant:{postMessage}}});
    try {
      await store.bind("51","410",permissions);
      expect(postMessage).not.toHaveBeenCalled();
      await store.bind("52","410",permissions);
      expect(postMessage).toHaveBeenCalledExactlyOnceWith("pause");
    } finally { vi.unstubAllGlobals(); }
  });

  it("身份变化使在途回复和旧检测结果都失效",async () => {
    let complete: (() => void) | undefined;
    sent.mockImplementationOnce((payload,options) => new Promise<void>(resolve => {
      complete = () => {
        options.onEvent?.({type:"accepted",session:saved});
        options.onEvent?.({type:"turn",item:turn(payload)});
        resolve();
      };
    }));
    store.fill("第一位用户的内容");
    await store.prepare();
    const sending = store.confirm();
    await vi.waitFor(() => expect(complete).toBeDefined());
    detect.mockResolvedValue({...available,devices:[]});
    await store.bind("52","410",["content.read"]);
    complete!();
    await sending;
    expect(store.active.turns).toHaveLength(0);
    expect(store.providers?.devices).toHaveLength(0);
    expect(store.conversations).toHaveLength(0);
    expect(store.canWrite).toBe(false);
  });
});
