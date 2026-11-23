import { createApp, h, nextTick, ref, type App } from "vue";
import { createMemoryHistory, createRouter, RouterView } from "vue-router";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import GeneralAccountEditor from "./GeneralAccountEditor.vue";

const api = vi.hoisted(() => ({
  identity: vi.fn(), profile: vi.fn(), saveRecord: vi.fn(), saveProfile: vi.fn(), saveDefaults: vi.fn(), connection: vi.fn(),
  scene: vi.fn(), saveScene: vi.fn(), domains: vi.fn(),
}));
vi.mock("../api", async (original) => ({
  ...await original<typeof import("../api")>(),
  getAccountContentDomains: api.domains, getPlatformAccountIdentity: api.identity, getAccountProfileSnapshot: api.profile,
  savePlatformAccountRecord: api.saveRecord, saveAccountProfile: api.saveProfile, saveAccountContentDefaults: api.saveDefaults,
  getAccountScenePreference: api.scene, saveAccountScenePreference: api.saveScene,
}));
vi.mock("./AccountConnectionParametersEditor.vue", async () => {
  const { defineComponent, h } = await import("vue");
  return { default: defineComponent({
    props: { disabled: Boolean },
    emits: ["dirty-change", "busy-change"],
    setup(props, { emit, expose }) {
      expose({
        save: async () => {
          if (props.disabled) return false;
          emit("busy-change", true);
          const ok = await api.connection();
          emit("busy-change", false);
          if (ok) emit("dirty-change", false);
          return ok;
        },
        discard: () => emit("dirty-change", false),
      });
      return () => h("button", { type: "button", disabled: props.disabled, onClick: () => emit("dirty-change", true) }, "修改连接参数");
    },
  }) };
});

const record = {
  id: "7", workspaceId: "1", platformKey: "linkedin", name: "产品分享", version: "3", identityVersion: 2,
  displayName: "保留历史昵称", externalAccountId: "provider-7", authorName: "历史署名", authStatus: "unconfigured",
};
const snapshot = {
  workspaceId: "1", accountId: "7", identityVersion: 2, profileVersion: 4, schemaVersion: 3, source: "userConfirmed",
  platformDeclaredContentTypes: ["image"],
  platformContentDefaults: { image: { imageCount: 3, canvas: { mode: "ratio", ratioWidth: 16, ratioHeight: 9 } } },
  profile: { positioning: "", domain: "产品", topics: [], audience: "", languageTag: "zh-CN",
    writingPersona: "历史角色", writingStyle: "案例", visualStyle: "简洁",
    constraints: { tone: "", notes: "保留历史说明", avoidTerms: ["禁用词"], mustPreserve: [] } },
};
let app: App;
let host: HTMLDivElement;
let router: ReturnType<typeof createRouter>;
const platformKey = ref("linkedin");
const scene = { workspaceId: "1", accountId: "7", identityVersion: 2, version: "1", supported: true,
  defaultTheme: "", stickerDefaultImageCount: 3, stickerDefaultRatio: "1280:1707", stickerDefaultCaptionWords: 120, stickerNotes: "" };
const flush = async () => { for (let i = 0; i < 8; i++) { await Promise.resolve(); await nextTick(); } };
const button = (text: string) => [...host.querySelectorAll("button")].find((item) => item.textContent === text)!;
async function fill(label: string, value: string) {
  const input = host.querySelector<HTMLInputElement>('input[aria-label="' + label + '"]')!;
  input.value = value;
  input.dispatchEvent(new Event("input", { bubbles: true }));
  await nextTick();
}
async function select(label: string, option: string) {
  const trigger = host.querySelector<HTMLButtonElement>(`[aria-label="${label}"]`)!;
  trigger.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
  await vi.waitFor(() => expect(document.querySelector('[role="option"]')).not.toBeNull());
  [...document.querySelectorAll<HTMLElement>('[role="option"]')].find(item => item.textContent?.trim() === option)!
    .dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
  await vi.waitFor(() => expect(trigger.textContent).toContain(option));
}
beforeEach(async () => {
  platformKey.value = "linkedin";
  api.domains.mockResolvedValue([{ key: "tech", label: "科技", enabled: true }]);
  api.identity.mockImplementation(async () => ({ ...record, platformKey: platformKey.value }));
  api.profile.mockResolvedValue(snapshot);
  api.saveRecord.mockImplementation(async (payload) => ({ ...record, ...payload, version: "4" }));
  api.saveProfile.mockImplementation(async (payload) => ({ ...snapshot, profile: payload.profile, profileVersion: 5 }));
  api.saveDefaults.mockImplementation(async (payload) => ({
    ...snapshot, profileVersion: 6, profile: { ...snapshot.profile, contentDefaults: payload.contentDefaults },
  }));
  api.connection.mockResolvedValue(true);
  api.scene.mockResolvedValue(scene);
  api.saveScene.mockImplementation(async (payload) => ({ ...scene, ...payload, version: "3" }));
  const view = { render: () => h(GeneralAccountEditor, {
    workspaceId: "1", platformKey: platformKey.value, platformName: "LinkedIn", accountId: "7", themeOptions: [], configTab: "wechat",
    onCancel: () => router.push("/accounts"),
  }) };
  router = createRouter({ history: createMemoryHistory(), routes: [
    { path: "/", component: view }, { path: "/accounts", component: { render: () => null } },
  ] });
  await router.push("/");
  app = createApp({ render: () => h(RouterView) });
  app.use(router);
  app.provide("shellSession", { permissions: ["account.manage"] });
  host = document.body.appendChild(document.createElement("div"));
  app.mount(host);
  await flush();
});
afterEach(() => { app.unmount(); document.body.innerHTML = ""; vi.resetAllMocks(); });

it("编辑后取消可返回继续编辑，也可确认放弃修改回列表，不强制保存", async () => {
  await fill("账号名称", "未保存的名称");
  button("取消").click();
  await vi.waitFor(() => expect(document.querySelector('[role="dialog"] footer')).not.toBeNull());
  const dialogButtons = () => [...document.querySelectorAll<HTMLButtonElement>('[role="dialog"] footer button')];
  expect(dialogButtons().map((item) => item.textContent?.trim())).toEqual(["返回", "确认"]);
  expect(document.querySelector('[role="dialog"]')?.textContent).toContain("放弃本次未保存的修改");
  dialogButtons()[0]!.click();
  await flush();
  expect(router.currentRoute.value.path).toBe("/");
  expect(host.querySelector<HTMLInputElement>('[aria-label="账号名称"]')?.value).toBe("未保存的名称");
  button("取消").click();
  await vi.waitFor(() => expect(document.querySelector('[role="dialog"] footer')).not.toBeNull());
  dialogButtons()[1]!.click();
  await vi.waitFor(() => expect(router.currentRoute.value.path).toBe("/accounts"));
  for (const save of [api.saveRecord, api.saveProfile, api.saveDefaults, api.saveScene, api.connection]) {
    expect(save).not.toHaveBeenCalled();
  }
});

it("已有账号直接展开简化表单，默认规格可编辑，统一保存保留历史字段", async () => {
  for (const label of ["基本信息", "平台连接", "账号画像", "创作默认"]) {
    const section = host.querySelector<HTMLElement>('section[aria-label="' + label + '"]')!;
    expect(section).not.toBeNull();
    expect(section.style.display).not.toBe("none");
  }
  expect(host.querySelector('details')).toBeNull();
  expect(host.querySelector('section[aria-label="账号画像"] [aria-label="目标读者"]')).not.toBeNull();
  expect(host.querySelector('section[aria-label="创作默认"] [aria-label="目标读者"]')).toBeNull();
  expect(host.querySelector('section[aria-label="创作默认"] [aria-label="必须包含"]')).toBeNull();
  expect(host.querySelector('section[aria-label="账号画像"] [aria-label="固定称呼和用词"]')).not.toBeNull();
  expect(host.textContent).not.toContain("编辑资料");
  expect(host.querySelector('[aria-label="账号配置区域"]')).toBeNull();
  expect(host.querySelector('button[aria-label="上传账号头像"]')).not.toBeNull();
  expect(host.querySelector<HTMLInputElement>('input[aria-label="生成张数"]')?.value).toBe("3");
  await fill("账号名称", "新名称");
  await fill("内容领域", "科技");
  await fill("生成张数", "5");
  expect(host.textContent).not.toContain("检测连接");
  expect(host.textContent).not.toContain("有未保存的修改");
  button("修改连接参数").click();
  await nextTick();
  button("保存账号").click();
  await flush();
  expect(api.saveRecord).toHaveBeenCalledWith(expect.objectContaining({ name: "新名称", displayName: "保留历史昵称", expectedVersion: "3" }));
  expect(api.saveProfile).toHaveBeenCalledWith(expect.objectContaining({
    expectedProfileVersion: 4,
    profile: expect.objectContaining({ domain: "科技", writingPersona: "历史角色", constraints: expect.objectContaining({ notes: "保留历史说明" }) }),
  }));
  expect(api.saveDefaults).toHaveBeenCalledWith(expect.objectContaining({ expectedProfileVersion: 5, contentDefaults: { image: { imageCount: 5 } } }));
  expect(api.connection).toHaveBeenCalledOnce();
  expect(button("保存账号").disabled).toBe(true);
});

it("保存期间锁定整页，部分失败后保留草稿，重试只提交未成功部分", async () => {
  let finish!: (value: unknown) => void;
  api.saveProfile.mockImplementationOnce(() => new Promise((resolve) => { finish = resolve; }));
  api.saveDefaults.mockRejectedValueOnce(new Error("默认值保存失败"));
  await fill("内容领域", "科技");
  await fill("生成张数", "5");
  button("修改连接参数").click();
  await nextTick();
  button("保存账号").click();
  await flush();
  expect(host.querySelector("fieldset")?.disabled).toBe(true);
  button("保存账号").click();
  expect(api.saveProfile).toHaveBeenCalledOnce();
  finish({ ...snapshot, profileVersion: 5, profile: { ...snapshot.profile, domain: "科技" } });
  await flush();
  expect(api.connection).not.toHaveBeenCalled();
  expect(host.textContent).toContain("默认值保存失败");
  expect(host.querySelector<HTMLInputElement>('input[aria-label="生成张数"]')?.value).toBe("5");
  expect(button("保存账号").disabled).toBe(false);
  button("保存账号").click();
  await flush();
  expect(api.saveProfile).toHaveBeenCalledOnce();
  expect(api.saveDefaults).toHaveBeenCalledTimes(2);
  expect(api.connection).toHaveBeenCalledOnce();
});

it("画像更新触发公众号偏好重读时，统一保存等待最新版本且不漏掉偏好草稿", async () => {
  platformKey.value = "wechat_mp";
  await flush();
  await select('文章排版', '简洁专业');
  await fill("内容领域", "科技");
  let finish!: (value: unknown) => void;
  api.scene.mockImplementationOnce(() => new Promise((resolve) => { finish = resolve; }));
  api.scene.mockResolvedValue({ ...scene, version: "2", stickerNotes: "其他入口更新", stickerDefaultCaptionWords: 240 });
  button("保存账号").click();
  await flush();
  expect(api.saveScene).not.toHaveBeenCalled();
  expect(button("保存账号").disabled).toBe(true);
  finish({ ...scene, version: "2", stickerNotes: "其他入口更新", stickerDefaultCaptionWords: 240 });
  await flush();
  expect(api.saveScene).toHaveBeenCalledWith(expect.objectContaining({ expectedVersion: "2", defaultTheme: 'professional-clean', stickerNotes: "其他入口更新", stickerDefaultCaptionWords: 240 }));
  expect(button("保存账号").disabled).toBe(true);
});

it("公众号两种模式在账号内配置，切换和统一保存保留各自默认值", async () => {
  api.profile.mockResolvedValue({ ...snapshot, platformDeclaredContentTypes: ["article", "image"],
    platformContentDefaults: { ...snapshot.platformContentDefaults, article: { targetWords: 800, imageCount: 3 } } });
  platformKey.value = "wechat_mp";
  await flush();
  expect(host.textContent).not.toContain("高级偏好");
  expect(host.querySelector('[aria-label="文章排版"]')?.closest('.hidden')).toBeNull();
  expect(host.querySelector('input[aria-label="已有配图数量"]')).toBeNull();
  expect(host.querySelector('[aria-label="历史设置"]')).toBeNull();
  await select('段落安排', '自动分段');
  await select('段落安排', '指定段数');
  await fill('段落目标', '4');
  await fill("文章篇幅（字）", "1200");
  const toggle = (label: string) => [...host.querySelectorAll("button")].find((item) => item.textContent === label)!;
  toggle("贴图号").click();
  await nextTick();
  await fill("生成张数", "4");
  expect(host.querySelector('[aria-label="配文字数"]')).toBeNull();
  expect(host.querySelector('[aria-label="贴图补充要求"]')).toBeNull();
  await select('图片画布', '固定像素');
  await select('图片画布', '使用平台默认');
  expect(host.querySelector<HTMLInputElement>('input[aria-label="宽比例"]')?.value).toBe('16');
  await fill('画面风格', '扁平插画');
  toggle("公众号").click(); await nextTick();
  expect(host.querySelector('[aria-label="文章篇幅（字）"]')).not.toBeNull();
  toggle("贴图号").click(); await nextTick();
  expect(host.querySelector<HTMLInputElement>('input[aria-label="画面风格"]')?.value).toBe('扁平插画');
  expect(host.textContent).not.toContain("视频号");
  toggle("公众号").click(); await nextTick();
  expect(host.querySelector<HTMLInputElement>('input[aria-label="文章篇幅（字）"]')?.value).toBe("1200");
  button("保存账号").click(); await flush();
  expect(api.saveDefaults).toHaveBeenCalledWith(expect.objectContaining({ contentDefaults: {
    article: { targetWords: 1200, paragraphCount: 4 }, image: { imageCount: 4 },
  } }));
  expect(api.saveProfile.mock.lastCall![0].profile).toMatchObject({ visualStyle: '简洁', mediaPreferences: { image: { style: '扁平插画' } } });
  expect(api.saveScene).not.toHaveBeenCalled();
});


it("编辑合并后的文章写法和文末提醒，完整保存保留其他历史画像", async () => {
  api.profile.mockResolvedValue({ ...snapshot, platformDeclaredContentTypes: ["article", "image"],
    profile: { ...snapshot.profile, mediaPreferences: { text: { structure: "结论先行", lengthPreference: "适度展开", referenceStyle: "文末来源" }, video: { pace: "自然" } } } });
  platformKey.value = "wechat_mp";
  await flush();
  const writing = host.querySelector<HTMLTextAreaElement>('[aria-label="自定义写法或大纲"]')!;
  expect(writing.value).toBe("案例；结论先行");
  writing.value = "先给判断，再用两个案例解释";
  writing.dispatchEvent(new Event("input", { bubbles: true }));
  await nextTick();
  host.querySelector<HTMLButtonElement>('[aria-label="关注提醒"]')!.click();
  await nextTick();
  await fill("关注文案", "关注获取后续案例");
  const body = host.querySelector<HTMLTextAreaElement>('[aria-label="固定称呼和用词"]')!;
  body.value = "保留历史说明；案例需注明来源";
  body.dispatchEvent(new Event("input", { bubbles: true }));
  await nextTick();
  button("保存账号").click();
  await flush();
  const saved = api.saveProfile.mock.lastCall![0].profile;
  expect(saved.writingStyle).toBe("先给判断，再用两个案例解释");
  expect(saved.mediaPreferences.text.structure).toBeUndefined();
  expect(saved.mediaPreferences.text.lengthPreference).toBeUndefined();
  expect(saved.mediaPreferences.text.referenceStyle).toBe("文末来源");
  expect(saved.mediaPreferences.video.pace).toBe("自然");
  expect(saved.writingPersona).toBe("历史角色");
  expect(saved.constraints.avoidTerms).toEqual(["禁用词"]);
  expect(saved.constraints.notes).toContain("保留历史说明");
  expect(saved.constraints.notes).toContain("案例需注明来源");
  expect(saved.constraints.notes).toContain("关注获取后续案例");
});
