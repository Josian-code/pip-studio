import { createApp, h, nextTick, provide, ref } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { afterEach, expect, it, vi } from "vitest";
import CreativeInputPanel from "./CreativeInputPanel.vue";
import { useCreativeWorkspaceStore } from "../model/creative-workspace.store";
import { getHotspotDetail } from "@/features/inspiration/hotspot/api";
vi.mock("@/shared/api/request", () => ({ apiGet: vi.fn(async () => []), apiPostJson: vi.fn(), apiPostForm: vi.fn() }));
vi.mock("../api/creative-brief.api", async (original) => ({
  ...await original<typeof import("../api/creative-brief.api")>(),
  getCreativeImageCanvases: vi.fn(async () => ({ options: [{ widthPx: 1024, heightPx: 1024 }] })),
}));
vi.mock("@/features/account", async (original) => ({ ...await original<typeof import("@/features/account")>(), pageWorkspacePlatforms: vi.fn(async () => ({ records: [], totalCount: 0 })) }));
vi.mock("@/features/inspiration/hotspot/api", async (original) => ({
  ...await original<typeof import("@/features/inspiration/hotspot/api")>(), getHotspotDetail: vi.fn(),
}));
vi.mock("@/features/inspiration", async (original) => ({
  ...await original<typeof import("@/features/inspiration")>(),
  listCreationHotspots: vi.fn(async () => ({ items: [], hasMore: false, nextOffset: 0 })),
  getHotspotFilters: vi.fn(async () => ({ channels: [], industries: [] })),
}));
let app: ReturnType<typeof createApp>;
afterEach(() => { app?.unmount(); document.body.innerHTML = ""; vi.clearAllMocks(); });
it("opens the picker only from the button and renders adopted sources as removable cards", async () => {
  const pinia = createPinia();
  setActivePinia(pinia);
  const store = useCreativeWorkspaceStore();
  store.changeInput({ creationMode: "general", creationMethod: "independent", contentType: "article" });
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/creation", component: { render: () => null } }] });
  await router.push("/creation");
  const host = document.createElement("div");
  document.body.append(host);
  app = createApp({ setup() {
    provide("shellSession", ref({ authenticated: true, permissions: ["content.write"] }));
    return () => h(CreativeInputPanel, { workspaceId: "11", identity: "11:user", locked: false });
  } }).use(pinia).use(router);
  app.mount(host);
  await nextTick();
  const method = [...host.querySelectorAll<HTMLButtonElement>('button')]
    .find((button) => button.querySelector('strong')?.textContent === "灵感创作")!;
  method.click();
  await nextTick();
  expect(store.input.creationMethod).toBe("inspiration");
  expect(document.querySelector('[role="dialog"]')).toBeNull();
  const open = [...host.querySelectorAll<HTMLButtonElement>('button')].find((button) => button.textContent?.trim() === "选择灵感")!;
  open.click();
  await vi.waitFor(() => expect(document.querySelector('.inspiration-picker')).not.toBeNull());
  document.querySelector<HTMLButtonElement>('[aria-label="关闭弹窗"]')!.click();
  await nextTick();
  vi.mocked(getHotspotDetail).mockResolvedValue({ item: { id: "71", title: "选中的灵感", summary: "卡片摘要" }, industries: [], channelOccurrences: [] });
  store.changeInput({ sources: [
    { kind: "link", url: "https://example.com/reference", label: "保留资料" },
    { kind: "inspiration", hotspotItemId: "71", label: "选中的灵感", adoptionRequestId: "adopt-71" },
  ] });
  await vi.waitFor(() => expect(host.querySelector('[aria-label="已选灵感"]')?.textContent).toContain("卡片摘要"));
  expect(host.querySelector('[aria-label="灵感来源"] h2')).toBeNull();
  expect(host.querySelector('[aria-label="创作方式"] [aria-label="已选灵感"]')).not.toBeNull();
  expect([...host.querySelectorAll('button')].some((button) => button.textContent?.trim() === "选择灵感")).toBe(false);
  expect(host.querySelector('.creative-source-list')?.textContent).not.toContain("选中的灵感");
  host.querySelector<HTMLButtonElement>('[aria-label="已选灵感"] [aria-label="移除来源引用"]')!.click();
  await nextTick();
  expect([...host.querySelectorAll('button')].some((button) => button.textContent?.trim() === "选择灵感")).toBe(true);
  expect(store.input.sources).toEqual([{ kind: "link", url: "https://example.com/reference", label: "保留资料" }]);
});

it("mode switching preserves values and automatic writing clears the inherited writing group", async () => {
  const pinia = createPinia();
  setActivePinia(pinia);
  const store = useCreativeWorkspaceStore();
  store.changeInput({ creationMode: "social", accountId: "7", creationMethod: "material", contentType: "article", intent: "装修报价怎么看" });
  store.profile = { workspaceId: "11", accountId: "7", platformKey: 'wechat_mp', identityVersion: 1, profileVersion: 1, schemaVersion: 3, source: "userConfirmed",
    platformContentDefaults: { article: { targetWords: 800, paragraphCount: 6 } },
    profile: { positioning: "帮助装修新手", domain: "家居", topics: ["报价"], audience: "首次装修家庭", languageTag: "", writingPersona: "", writingStyle: "案例讲解", visualStyle: "",
      constraints: { tone: "直接简洁", notes: "保留实际数字\n文末关注提示：关闭", mustPreserve: ["准确品牌名称"], avoidTerms: [] },
      mediaPreferences: { text: { structure: "结论先行", lengthPreference: "适度展开" } } } };
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/creation", component: { render: () => null } }] });
  await router.push("/creation");
  const host = document.body.appendChild(document.createElement("div"));
  app = createApp({ render: () => h(CreativeInputPanel, { workspaceId: "11", identity: "11:user", locked: false }) }).use(pinia).use(router);
  app.mount(host);
  await nextTick();
  const click = async (text: string) => { [...host.querySelectorAll<HTMLButtonElement>('button')].find((button) => button.textContent?.trim() === text)!.click(); await nextTick(); };
  expect(host.querySelector('details')).toBeNull();
  expect(host.querySelector('[aria-label="本次目标受众"]')).toBeNull();
  expect(host.querySelector('[aria-label="本次表达语气"]')).toBeNull();
  expect(host.querySelector('[aria-label="关注提示"]')).not.toBeNull();
  const follow = () => host.querySelector<HTMLButtonElement>('[aria-label="关注提示"]');
  follow()!.click(); await nextTick();
  expect(store.input.requirements?.notes).toContain('文末关注提示：开启');
  expect(host.querySelector<HTMLInputElement>('[aria-label="关注提示文案"]')?.value).toBe('欢迎关注，获取更多相关内容。');
  await click('自定义字数');
  for (const [label, value] of [['自定义字数', '1750'], ['正文配图数量', '0']] as const) {
    const input = host.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)!;
    input.value = value;
    input.dispatchEvent(new Event('input', { bubbles: true })); await nextTick();
  }
  expect(store.input.requirements).toMatchObject({targetWords: 1750, articleImageCount: 0});
  store.changeInput({contentType: 'image'}); await nextTick();
  expect(follow()).toBeNull();
  expect(host.querySelector('[aria-label="图片尺寸和比例"]')).not.toBeNull();
  store.changeInput({contentType: 'article'}); await nextTick();
  expect(follow()!.getAttribute('aria-checked')).toBe('true');
  store.profile.platformKey = 'other'; await nextTick();
  expect(follow()).toBeNull();
  store.profile.platformKey = 'wechat_mp'; await nextTick();
  follow()!.click(); await nextTick();
  expect(host.querySelector('[aria-label="文章篇幅"][role="group"]')).not.toBeNull();
  expect(host.querySelector('[aria-label="文章篇幅"][role="combobox"]')).toBeNull();
  expect(host.querySelector('[aria-label="风险提示文案"]')).toBeNull();
  expect(host.querySelector('[aria-label="文章写法"]')).toBeNull();
  await click("专业模式");
  expect(host.querySelector('[aria-label="文末附加"]')).not.toBeNull();
  const writing = host.querySelector<HTMLButtonElement>('[aria-label="文章写法"]')!;
  expect(host.querySelector('details')).toBeNull();
  expect(host.querySelector('[aria-label="本次账号定位"]')).toBeNull();
  expect(host.querySelector('[aria-label="其他写作要求"]')).toBeNull();
  expect(host.querySelector<HTMLInputElement>('[aria-label="本次表达语气"]')?.value).toBe("直接简洁");
  writing.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
  await vi.waitFor(() => expect(document.querySelector('[role="option"]')).not.toBeNull());
  [...document.querySelectorAll<HTMLElement>('[role="option"]')].find((option) => option.textContent?.trim() === "自动安排")!
    .dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
  await vi.waitFor(() => expect(store.input.requirements).toMatchObject({ writingStyle: "", mediaPreferences: { text: { structure: "", lengthPreference: "" } } }));
  expect(store.input.requirements?.paragraphCount).toBeUndefined();
  expect(store.profile.profile.mediaPreferences?.text?.structure).toBe("结论先行");
  await click("简易模式");
  await confirmSimple();
  expect(store.input.requirements?.writingStyle).toBeUndefined();
  expect(host.querySelector("details")).toBeNull();
  await click("专业模式");
  expect(store.input.requirements?.writingStyle).toBe('');
  host.querySelector<HTMLButtonElement>('button[aria-label="还原创作设置"]')!.click(); await nextTick();
  expect(store.input.requirements?.writingStyle).toBeUndefined();
  expect(store.input.requirements?.paragraphCount).toBeUndefined();
  expect(store.input.requirements?.mediaPreferences).toBeUndefined();
  expect(store.profile.platformContentDefaults?.article?.paragraphCount).toBe(6);
  expect(store.profile.profile.constraints.notes).toBe("保留实际数字\n文末关注提示：关闭");
});

async function mountSocialForm(contentType: "article" | "image") {
  const pinia = createPinia();
  setActivePinia(pinia);
  const store = useCreativeWorkspaceStore();
  store.changeInput({ creationMode: "social", accountId: "7", contentType,
    creationMethod: "material", intent: "介绍新手养猫的准备事项" });
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/creation", component: { render: () => null } }] });
  await router.push("/creation");
  const host = document.body.appendChild(document.createElement("div"));
  app = createApp({ render: () => h(CreativeInputPanel, { workspaceId: "11", identity: "11:user", locked: false }) }).use(pinia).use(router);
  app.mount(host);
  await nextTick();
  const click = async (text: string) => {
    [...host.querySelectorAll<HTMLButtonElement>('button')].find((button) => button.textContent?.trim() === text)!.click();
    await nextTick();
  };
  return { host, store, click };
}

async function confirmSimple() {
  const dialog = document.querySelector('[role="dialog"]')!;
  [...dialog.querySelectorAll('button')].find(button => button.textContent?.trim() === '切换到简易模式')!.click();
  await nextTick();
}

it("pauses professional settings and restores defaults without losing the intent", async () => {
  const { host, store, click } = await mountSocialForm("article");
  store.changeInput({ requirements: { targetWords: 1500, tone: "专业严谨", writingStyle: "实用指南", audience: "首次养猫的人",
    positioning: "保留的历史定位", paragraphCount: 3, mustPreserve: ["真实名称"], avoidTerms: ["保证"],
    notes: "保留已核实数据\n文末关注提示：关闭",
    mediaPreferences: { text: { structure: "先讲准备，再讲避坑", referenceStyle: "文末列出来源", lengthPreference: "价格重点详写" } } } });
  await nextTick();
  await click("专业模式");
  expect(host.querySelector('[aria-label="关注提示"]')).toBeNull();
  await click("简易模式");
  await confirmSimple();
  expect(store.input.requirements).toEqual({targetWords: 1500});
  host.querySelector<HTMLButtonElement>('button[aria-label="还原创作设置"]')!.click(); await nextTick();
  await click("专业模式");
  expect(store.input.requirements).toEqual({});
  expect(store.input.intent).toBe('介绍新手养猫的准备事项');
});

it("uses image controls and preserves the image overrides across mode changes", async () => {
  const { host, store, click } = await mountSocialForm("image");
  store.changeInput({ requirements: { imageCount: 3, widthPx: 1024, heightPx: 1024,
    mediaPreferences: { image: { style: "水彩插画", composition: "主体居中" } } } });
  await nextTick();
  expect(host.querySelector('[aria-label="图片数量"]')).not.toBeNull();
  expect(host.querySelector('[aria-label="本次画面风格"]')).toBeNull();
  expect(host.querySelector('[aria-label="文章篇幅"]')).toBeNull();
  expect(host.querySelector('[aria-label="文末附加"]')).toBeNull();
  expect(host.querySelector<HTMLTextAreaElement>('textarea[aria-label="创作想法"]')?.placeholder).not.toContain("文章");
  await click("专业模式");
  expect(host.querySelector('[aria-label="本次画面风格"]')).not.toBeNull();
  expect(host.querySelector('[aria-label="本次画面构图"]')).not.toBeNull();
  expect(host.querySelector('details')).toBeNull();
  await click("简易模式");
  await confirmSimple();
  expect(store.input.requirements).toEqual({imageCount: 3, widthPx: 1024, heightPx: 1024});
  await click('专业模式');
  expect(store.input.requirements?.mediaPreferences?.image?.style).toBe('水彩插画');
  host.querySelector<HTMLButtonElement>('button[aria-label="还原创作设置"]')!.click(); await nextTick();
  expect(store.input.requirements).toEqual({});
});

it("allows an invalid historical paragraph limit to be corrected without clearing other requirements", async () => {
  const { host, store, click } = await mountSocialForm("article");
  store.changeInput({ requirements: { paragraphCount: -1, tone: "亲切自然" } });
  await nextTick();
  expect(host.textContent).toContain("段落数量需填写");
  await click("取消无效段落限制");
  expect(store.input.requirements).toMatchObject({ paragraphCount: 0, tone: "亲切自然" });
  expect(host.textContent).not.toContain("取消无效段落限制");
});
