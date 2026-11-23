import { createApp, h, nextTick, reactive, type App } from "vue";
import { createPinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import InspirationPicker from "./InspirationPicker.vue";
import { getInspirationSubscriptionDetail, listInspirationFollows } from "../api/subscription.api";
import type { InspirationRouteState } from "../model/route-state";

const infinite = vi.hoisted(() => ({ load: () => {}, canLoad: (): boolean => false }));
vi.mock("@vueuse/core", async (original) => ({
  ...await original<typeof import("@vueuse/core")>(),
  useInfiniteScroll: (_target: unknown, load: () => void, options: { canLoadMore: () => boolean }) => {
    infinite.load = load;
    infinite.canLoad = options.canLoadMore;
  },
}));
vi.mock("../api/subscription.api", async (original) => ({
  ...await original<typeof import("../api/subscription.api")>(),
  listInspirationFollows: vi.fn(),
  getInspirationSubscriptionDetail: vi.fn(),
}));

let app: App;
let host: HTMLDivElement;
beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(listInspirationFollows).mockResolvedValue([
    { followId: "1", followScene: "hotlist", targetType: "platform", targetId: "91", platformId: "91",
      inspirationType: "hotlist", key: "zhihu", name: "知乎", pinned: false, sortWeight: 0, unreadCount: 0 },
    { followId: "2", followScene: "subscription", targetType: "channel", targetId: "81", channelId: "81",
      inspirationType: "video", key: "film", name: "影视飓风", pinned: false, sortWeight: 0, unreadCount: 2 },
  ]);
});
afterEach(() => { app?.unmount(); document.body.innerHTML = ""; });

async function mount() {
  host = document.createElement("div");
  document.body.append(host);
  const router = createRouter({ history: createMemoryHistory(), routes: [
    { path: "/creation", component: { render: () => null } },
    { path: "/ideas", component: { render: () => null } },
  ] });
  await router.push("/creation?briefId=123");
  const events = { navigate: vi.fn(), subscription: vi.fn(), hotspot: vi.fn(), search: vi.fn(), load: vi.fn() };
  const props = reactive({
    workspaceId: "11", navigation: { type: "hotlist", view: "subscription" } as InspirationRouteState,
    subscriptions: [{ itemId: "9223372036854775807", title: "一条订阅灵感", channelName: "影视飓风", inspirationType: "video",
      summary: "已经采集的真实摘要", coverUrl: "/cover.jpg", publishedTime: "2026-10-26T09:00:00" }],
    hotspots: [{ hotspotItemId: "9223372036854775806", title: "一个热点", source: "知乎 · 热榜", summary: "热点摘要" }],
    filters: { industries: [], channels: [] }, filterError: "", industry: "", channel: "", keyword: "",
    loading: false, error: "", hasMore: true, disabled: false,
  });
  app = createApp({ render: () => h(InspirationPicker, { ...props,
    onNavigate: (value) => { events.navigate(value); props.navigation = value; },
    onSelectSubscription: events.subscription, onSelectHotspot: events.hotspot,
    onSearch: events.search, onLoadMore: events.load,
  }) });
  app.use(createPinia()).use(router).mount(host);
  await vi.waitFor(() => expect(host.textContent).toContain("影视飓风"));
  await nextTick();
  return { props, events, router };
}

function button(label: string) {
  const found = [...host.querySelectorAll<HTMLButtonElement>("button")]
    .find((element) => element.textContent?.trim() === label || element.getAttribute("aria-label") === label);
  if (!found) throw new Error(`没有找到按钮：${label}`);
  return found;
}

it("uses the module's type, favorites, and subscriptions menu without leaving creation", async () => {
  const { events, router } = await mount();
  expect(host.querySelectorAll(".studio-inspiration-type-item")).toHaveLength(6);
  expect(host.querySelector('[aria-label="收藏"]')?.textContent).toContain("知乎");
  expect(host.querySelector('[aria-label="订阅"]')?.textContent).toContain("影视飓风");
  expect(host.textContent).not.toContain("新增订阅");
  button("视频").click();
  await nextTick();
  expect(events.navigate).toHaveBeenLastCalledWith(expect.objectContaining({ type: "video", view: "subscription", channelId: undefined }));
  host.querySelector<HTMLButtonElement>('[aria-label="订阅"] .studio-inspiration-follow-list button')!.click();
  expect(events.navigate).toHaveBeenLastCalledWith(expect.objectContaining({ type: "video", channelId: "81" }));
  host.querySelector<HTMLButtonElement>('[aria-label="收藏"] button')!.click();
  expect(events.navigate).toHaveBeenLastCalledWith(expect.objectContaining({ type: "hotlist", view: "hotlist", platformId: "91" }));
  expect(router.currentRoute.value.fullPath).toBe("/creation?briefId=123");
});

it("shows preview content and hands the unchanged source identity to creation", async () => {
  const { events, props } = await mount();
  expect(host.textContent).toContain("已经采集的真实摘要");
  expect(host.querySelector<HTMLImageElement>('.inspiration-picker-cover img')?.getAttribute("src")).toBe("/cover.jpg");
  button("选用").click();
  expect(events.subscription).toHaveBeenCalledWith(props.subscriptions[0]);
  expect(host.textContent).not.toContain("创作方向");
  props.navigation = { type: "hotlist", view: "hotlist" };
  await nextTick();
  button("选用").click();
  expect(events.hotspot).toHaveBeenCalledWith(props.hotspots[0]);
});

it("searches explicitly and gates infinite loading on loading, error and end states", async () => {
  const { events, props } = await mount();
  const input = host.querySelector<HTMLInputElement>('[aria-label="搜索灵感"]')!;
  input.value = "摄影";
  input.dispatchEvent(new Event("input", { bubbles: true }));
  await nextTick();
  host.querySelector("form")!.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  expect(events.search).toHaveBeenCalledWith("摄影");
  expect(infinite.canLoad()).toBe(true);
  infinite.load();
  expect(events.load).toHaveBeenCalledOnce();
  props.loading = true;
  await nextTick();
  expect(infinite.canLoad()).toBe(false);
  props.loading = false;
  props.error = "读取失败";
  await nextTick();
  expect(infinite.canLoad()).toBe(false);
  props.error = "";
  props.hasMore = false;
  await nextTick();
  expect(infinite.canLoad()).toBe(false);
  props.disabled = true;
  await nextTick();
  expect(button("选用").disabled).toBe(true);
});

it("opens the real source detail without adopting or leaving creation", async () => {
  vi.mocked(getInspirationSubscriptionDetail).mockResolvedValue({
    itemId: "9223372036854775807", title: "一条订阅灵感", channelId: "81", channelKey: "film",
    channelName: "影视飓风", inspirationType: "article", contentBody: "可阅读的灵感正文",
    contentFormat: "text", contentStatus: "ready", contentSizeBytes: 20, media: [],
  });
  const { events, router } = await mount();
  button("查看灵感详情：一条订阅灵感").click();
  await vi.waitFor(() => expect(document.body.textContent).toContain("可阅读的灵感正文"));
  expect(getInspirationSubscriptionDetail).toHaveBeenCalledWith("9223372036854775807");
  expect(events.subscription).not.toHaveBeenCalled();
  expect(router.currentRoute.value.fullPath).toBe("/creation?briefId=123");
  expect(document.querySelector('[role="dialog"]')).toBeNull();
  expect(host.querySelector<HTMLElement>('.inspiration-picker')!.style.display).toBe('none');
  expect(infinite.canLoad()).toBe(false);
  const detail = host.querySelector('[aria-label="灵感详情"]')!;
  const select = [...detail.querySelectorAll<HTMLButtonElement>("button")].find((item) => item.textContent?.trim() === "选用")!;
  select.click();
  expect(events.subscription).toHaveBeenCalledOnce();
  const viewport = host.querySelector<HTMLElement>('.inspiration-picker-results')!;
  viewport.scrollTop = 320;
  button('返回列表').click();
  await nextTick();
  expect(host.querySelector('[aria-label="灵感详情"]')).toBeNull();
  expect(host.querySelector<HTMLElement>('.inspiration-picker')!.style.display).not.toBe('none');
  expect(viewport.scrollTop).toBe(320);
  expect(infinite.canLoad()).toBe(true);
});
