import { createApp, effectScope, h, ref } from "vue";
import { createRouter, createMemoryHistory, RouterView } from "vue-router";
import { createPinia } from "pinia";
import GeneralAccountEditor from "../../ui/GeneralAccountEditor.vue";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { useGeneralAccountEditor } from "./useGeneralAccountEditor";
import { useAccountCreation } from "./useAccountCreation";

const api = vi.hoisted(() => ({ setup: vi.fn(), record: vi.fn(), profile: vi.fn(), saveProfile: vi.fn(), defaults: vi.fn(), upload: vi.fn(),
  read: vi.fn(), prepare: vi.fn(), execute: vi.fn(), recover: vi.fn(), command: vi.fn(), confirm: vi.fn(), scene: vi.fn(), saveScene: vi.fn() }));
vi.mock("../../api", () => ({ getPlatformAccountSetup: api.setup, savePlatformAccountRecord: api.record,
  getAccountContentDomains: vi.fn(async () => [{ key: "tech", label: "科技", enabled: true }]), getPlatformAccountIdentity: vi.fn(), getAccountProfileSnapshot: api.profile,
  saveAccountProfile: api.saveProfile, saveAccountContentDefaults: api.defaults, uploadPlatformAccountAvatar: api.upload,
  getAccountConnectionParameters: api.read, prepareAccountConnectionParameters: api.prepare,
  executeAccountConnectionParameters: api.execute, recoverAccountConnectionParameters: api.recover,
  getAccountScenePreference: api.scene, saveAccountScenePreference: api.saveScene }));
vi.mock("@/features/execution/command", () => ({ buildCommandIdempotencyKey: () => "create-key",
  getCommandDetail: api.command, confirmCommand: api.confirm, cancelCommand: vi.fn() }));
const method = { key: "app", type: "appCredentials", displayName: "AppID / Secret", description: "", connectionSupported: true,
  fields: [{ key: "appId", label: "AppID", inputType: "text", secret: false, required: true, maxLength: 255 },
    { key: "secret", label: "Secret", inputType: "password", secret: true, required: true, maxLength: 255 }] };
const identity = { id: "7", workspaceId: "1", platformKey: "wechat_mp", name: "测试账号", version: "1", identityVersion: 1,
  externalAccountId: "", authorName: "", authVersion: 1, authStatus: "unconfigured", credentialConfigured: false };
const profile = { workspaceId: "1", accountId: "7", identityVersion: 1, profileVersion: 1, schemaVersion: 3,
  platformDeclaredContentTypes: ["article", "image"], platformContentDefaults: { article: { targetWords: 800 }, image: { imageCount: 3 } },
  profile: { positioning: "", domain: "", topics: [], audience: "", languageTag: "", writingPersona: "", writingStyle: "", visualStyle: "",
    constraints: { tone: "", notes: "", avoidTerms: [], mustPreserve: [] } } };
const state = { workspaceId: "1", accountId: "7", accountVersion: "1", identityVersion: 1, authVersion: 1,
  credentialVersion: null, platformVersion: "1", selectedMethodKey: null, methods: [method], values: {}, secretConfigured: {} };
let scope: ReturnType<typeof effectScope>;
let editor: ReturnType<typeof useGeneralAccountEditor>;
let creation: ReturnType<typeof useAccountCreation>;
const target = ref({ workspaceId: "1", platformKey: "wechat_mp" });
beforeEach(async () => {
  vi.resetAllMocks(); sessionStorage.clear();
  target.value = { workspaceId: "1", platformKey: "wechat_mp" };
  api.setup.mockResolvedValue({ platformKey: "wechat_mp", platformVersion: "1", methods: [method],
    platformDeclaredContentTypes: ["article", "image"], platformContentDefaults: { article: { targetWords: 800, paragraphCount: 6, imageCount: 3 }, image: { canvas: { mode: "ratio", ratioWidth: 16, ratioHeight: 9 }, imageCount: 3 } } });
  api.record.mockResolvedValue(identity);
  api.profile.mockResolvedValue(profile);
  const scene = { workspaceId: "1", accountId: "7", identityVersion: 2, version: null, supported: true,
    defaultTheme: "professional-clean", stickerDefaultImageCount: 3, stickerDefaultRatio: "1280:1707", stickerDefaultCaptionWords: 120, stickerNotes: "" };
  api.scene.mockResolvedValue(scene);
  api.saveScene.mockImplementation(async (payload) => ({ ...scene, ...payload, version: "1" }));
  api.read.mockResolvedValue(state);
  api.prepare.mockResolvedValue({ workspaceId: "1", accountId: "7", commandId: "9", status: "awaitingConfirmation",
    methodKey: "app", methodName: "AppID / Secret", values: { appId: "wx-demo" }, fields: method.fields });
  api.command.mockResolvedValue({ command: { workspaceId: "1", activePlatformAccountId: "7", commandId: "9", status: "awaitingConfirmation" } });
  api.execute.mockResolvedValue({ ...state, selectedMethodKey: "app", values: { appId: "wx-demo" }, secretConfigured: { secret: true } });
  scope = effectScope();
  scope.run(() => {
    editor = useGeneralAccountEditor(() => target.value, vi.fn());
    creation = useAccountCreation({ target: () => target.value, editor, disabled: () => false });
  });
  await vi.waitFor(() => expect(creation.setup.value).not.toBeNull());
  editor.form.name = "测试账号";
});
afterEach(() => scope.stop());

it("无需先建账号即可展示平台字段，一次保存资料和密钥", async () => {
  expect(api.record).not.toHaveBeenCalled();
  expect(creation.method.value?.fields).toHaveLength(2);
  creation.values.value = { appId: "wx-demo" };
  creation.secrets.value = { secret: "example-secret" };
  expect(await creation.save()).toBe(true);
  expect(api.record).toHaveBeenCalledOnce();
  expect(JSON.stringify(api.record.mock.calls)).not.toContain("example-secret");
  expect(JSON.stringify(api.prepare.mock.calls)).not.toContain("example-secret");
  expect(api.execute).toHaveBeenCalledWith({ workspaceId: "1", commandId: "9", secretValues: { secret: "example-secret" } });
  expect(creation.secrets.value).toEqual({});
  expect(editor.identity.value?.id).toBe("7");
});
it("部分必填参数缺失时先校验，全部留空则只保存账号", async () => {
  creation.values.value = { appId: "wx-demo" };
  expect(await creation.save()).toBe(false);
  expect(creation.message.value).toContain("Secret");
  expect(api.record).not.toHaveBeenCalled();
  creation.values.value = {};
  expect(await creation.save()).toBe(true);
  expect(api.prepare).not.toHaveBeenCalled();
  expect(editor.identity.value?.id).toBe("7");
});
it("连接准备校验失败后重试不重复创建账号", async () => {
  creation.values.value = { appId: "wx-demo" };
  creation.secrets.value = { secret: "example-secret" };
  api.prepare.mockRejectedValueOnce(Object.assign(new Error("参数需重填"), { status: 400, code: 10001 }));
  expect(await creation.save()).toBe(false);
  creation.secrets.value = { secret: "corrected-secret" };
  expect(await creation.save()).toBe(true);
  expect(api.record).toHaveBeenCalledOnce();
  expect(api.execute.mock.calls[0]?.[0].secretValues).toEqual({ secret: "corrected-secret" });
});
it("保存期间切换平台不会把旧连接参数发送给新目标", async () => {
  let resolveRecord!: (value: typeof identity) => void;
  api.record.mockImplementationOnce(() => new Promise((resolve) => { resolveRecord = resolve; }));
  creation.values.value = { appId: "wx-demo" };
  creation.secrets.value = { secret: "old-secret" };
  const saving = creation.save();
  target.value = { workspaceId: "2", platformKey: "douyin" };
  resolveRecord(identity);
  expect(await saving).toBe(false);
  expect(api.prepare).not.toHaveBeenCalled();
  expect(creation.secrets.value).toEqual({});
});

it("新增页同屏展示账号、AppID、Secret、画像与默认值，只有一次保存", async () => {
  const host = document.body.appendChild(document.createElement("div"));
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/new", component: { render: () => null } }] });
  await router.push("/new");
  const app = createApp({ render: () => h(GeneralAccountEditor, { workspaceId: "1", platformKey: "wechat_mp", platformName: "微信公众号",
    accountId: null, themeOptions: [], configTab: "wechat" }) });
  app.use(createPinia()); app.use(router); app.provide("shellSession", { permissions: ["account.manage"] });
  app.mount(host);
  try {
    await vi.waitFor(() => expect(host.querySelector('input[aria-label="Secret"]')).not.toBeNull());
    expect(host.querySelector('input[aria-label="账号名称"]')).not.toBeNull();
    expect(host.querySelector('input[aria-label="AppID"]')).not.toBeNull();
    expect(host.querySelector('input[aria-label="Secret"]')?.getAttribute("type")).toBe("password");
    expect(host.querySelector('[aria-label="账号画像"]')).not.toBeNull();
    expect(host.querySelector('[aria-label="创作默认"]')).not.toBeNull();
    expect(host.querySelector('input[aria-label="目标字数"]')).not.toBeNull();
    expect(host.querySelector("details")).toBeNull();
    expect(host.querySelector('[role="switch"]')).toBeNull();
    for (const label of ["内容领域", "目标受众", "表达语气", "关注主题"]) {
      expect(host.querySelector(`input[aria-label="${label}"]`)).not.toBeNull();
    }
    expect(host.querySelector('textarea[aria-label="一句话介绍"]')).not.toBeNull();
    expect(host.querySelector('input[type="file"]')).not.toBeNull();
    for (const label of ["表达角色", "平台昵称", "头像地址", "内容结构", "画面风格", "禁用表达"]) {
      expect(host.textContent).not.toContain(label);
    }
    expect(host.querySelectorAll('[aria-label="账号画像"] input:not([type="hidden"]), [aria-label="账号画像"] textarea')).toHaveLength(5);
    expect(host.querySelector<HTMLInputElement>('input[aria-label="目标字数"]')?.value).toBe("800");
    expect(host.textContent).not.toContain("继承");
    expect(host.querySelector('button[aria-label="内容领域填写说明"]')).toBeNull();
    expect(host.querySelector('button[aria-label="账号名称填写说明"]')).toBeNull();
    expect([...host.querySelectorAll('button[aria-label$="填写说明"]')].every((button) => button.closest("h3, h4, h5"))).toBe(true);
    expect(host.textContent).not.toContain("下一步");
    expect([...host.querySelectorAll("button")].filter((button) => button.textContent === "保存账号")).toHaveLength(1);
    expect(document.querySelector('[role="dialog"]')).toBeNull();
    expect(api.record).not.toHaveBeenCalled();
  } finally { app.unmount(); host.remove(); }
});

it("新增公众号一并保存贴图配文；偏好失败时保留草稿，重试不重复创建账号", async () => {
  const host = document.body.appendChild(document.createElement("div"));
  const saved = vi.fn();
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/new", component: { render: () => null } }] });
  await router.push("/new");
  const app = createApp({ render: () => h(GeneralAccountEditor, { workspaceId: "1", platformKey: "wechat_mp", platformName: "微信公众号",
    accountId: null, themeOptions: [], configTab: "wechat", onSaved: saved }) });
  app.use(createPinia()); app.use(router); app.provide("shellSession", { permissions: ["account.manage"] });
  app.mount(host);
  try {
    await vi.waitFor(() => expect(host.querySelector('[aria-label="创作默认的内容形式"]')).not.toBeNull());
    const button = (text: string) => [...host.querySelectorAll("button")].find((item) => item.textContent === text)!;
    const name = host.querySelector<HTMLInputElement>('input[aria-label="账号名称"]')!;
    name.value = "测试账号"; name.dispatchEvent(new Event("input", { bubbles: true }));
    button("贴图号").click();
    await vi.waitFor(() => expect(host.querySelector('[aria-label="生成张数"]')).not.toBeNull());
    const notes = host.querySelector<HTMLTextAreaElement>('textarea[aria-label="贴图补充要求"]')!;
    notes.value = "保存新账号的贴图要求"; notes.dispatchEvent(new Event("input", { bubbles: true }));
    api.saveScene.mockRejectedValueOnce(new Error("偏好保存暂时失败"));
    await vi.waitFor(() => expect(button("保存账号").disabled).toBe(false));
    button("保存账号").click();
    await vi.waitFor(() => expect(host.textContent).toContain("偏好保存暂时失败"));
    expect(api.record).toHaveBeenCalledOnce();
    expect(saved).not.toHaveBeenCalled();
    expect(host.querySelector<HTMLTextAreaElement>('textarea[aria-label="贴图补充要求"]')?.value).toBe("保存新账号的贴图要求");
    button("保存账号").click();
    await vi.waitFor(() => expect(saved).toHaveBeenCalledWith("7"));
    expect(api.record).toHaveBeenCalledOnce();
    expect(api.saveScene).toHaveBeenLastCalledWith(expect.objectContaining({ accountId: "7", expectedIdentityVersion: 2,
      defaultTheme: "professional-clean", stickerDefaultCaptionWords: 120, stickerNotes: "保存新账号的贴图要求" }));
  } finally { app.unmount(); host.remove(); }
});

it("首次连接执行失败展示真实原因，不误报为找到上次配置，重试不重复建账号", async () => {
  creation.values.value = { appId: "wx-demo" };
  creation.secrets.value = { secret: "example-secret" };
  api.execute.mockRejectedValueOnce(Object.assign(new Error("凭据加密密钥未部署或不可用，请联系管理员"), { status: 200, code: 10015 }));
  expect(await creation.save()).toBe(false);
  expect(creation.message.value).toBe("账号资料已保存，连接配置未完成：凭据加密密钥未部署或不可用，请联系管理员");
  expect(creation.message.value).not.toContain("上次连接配置");
  expect(creation.secrets.value).toEqual({});
  creation.secrets.value = { secret: "retry-secret" };
  expect(await creation.save()).toBe(true);
  expect(api.record).toHaveBeenCalledOnce();
  expect(api.prepare).toHaveBeenCalledOnce();
});

it("从贴图号入口打开时直接展示贴图创作默认", async () => {
  const host = document.body.appendChild(document.createElement("div"));
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/new", component: { render: () => null } }] });
  await router.push("/new");
  const app = createApp({ render: () => h(GeneralAccountEditor, { workspaceId: "1", platformKey: "wechat_mp", platformName: "微信公众号",
    accountId: null, themeOptions: [], configTab: "sticker" }) });
  app.use(createPinia()); app.use(router); app.provide("shellSession", { permissions: ["account.manage"] });
  app.mount(host);
  try {
    await vi.waitFor(() => expect(host.querySelector('[aria-label="生成张数"]')).not.toBeNull());
    expect(host.querySelector("h2")?.textContent).toBe("新增公众号账号");
    expect(host.querySelector('[aria-label="目标字数"]')).toBeNull();
  } finally { app.unmount(); host.remove(); }
});

it("离开提示返回时保留草稿，确认后放弃修改离开且不保存", async () => {
  const host = document.body.appendChild(document.createElement("div"));
  const saved = vi.fn();
  const router = createRouter({ history: createMemoryHistory(), routes: [
    { path: "/new", component: GeneralAccountEditor, props: { workspaceId: "1", platformKey: "wechat_mp", platformName: "公众号", accountId: null, themeOptions: [], configTab: "wechat", onSaved: saved } },
    { path: "/accounts", component: { render: () => null } },
  ] });
  await router.push("/new");
  const app = createApp({ render: () => h(RouterView) });
  app.use(createPinia()); app.use(router); app.provide("shellSession", { permissions: ["account.manage"] });
  app.mount(host);
  try {
    await vi.waitFor(() => expect(host.querySelector('[aria-label="账号名称"]')).not.toBeNull());
    const name = host.querySelector<HTMLInputElement>('[aria-label="账号名称"]')!;
    name.value = "保留的草稿"; name.dispatchEvent(new Event("input", { bubbles: true }));
    const navigating = router.push("/accounts");
    await vi.waitFor(() => expect(document.querySelector('[role="dialog"] footer')).not.toBeNull());
    const buttons = [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] footer button')];
    expect(buttons.map((button) => button.textContent?.trim())).toEqual(["返回", "确认"]);
    buttons[0]!.click();
    await navigating;
    expect(router.currentRoute.value.path).toBe("/new");
    expect(name.value).toBe("保留的草稿");
    expect(api.record).not.toHaveBeenCalled();
    const leavingAfterDiscard = router.push("/accounts");
    await vi.waitFor(() => expect(document.querySelector('[role="dialog"] footer')).not.toBeNull());
    [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] footer button')].find((button) => button.textContent?.trim() === "确认")!.click();
    await leavingAfterDiscard;
    expect(router.currentRoute.value.path).toBe("/accounts");
    expect(api.record).not.toHaveBeenCalled();
    expect(saved).not.toHaveBeenCalled();
  } finally { app.unmount(); host.remove(); }
});
