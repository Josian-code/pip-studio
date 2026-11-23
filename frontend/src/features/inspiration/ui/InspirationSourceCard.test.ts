import { createApp, h, nextTick, reactive } from "vue";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import InspirationSourceCard from "./InspirationSourceCard.vue";
import { getHotspotDetail, getHotspotSourceDetail } from "../hotspot/api";
import { getInspirationSubscriptionDetail } from "../api/subscription.api";
import type { InspirationSubscriptionDetail } from "../api";
vi.mock("../hotspot/api", () => ({ getHotspotDetail: vi.fn(), getHotspotSourceDetail: vi.fn() }));
vi.mock("../api/subscription.api", async (original) => ({
  ...await original<typeof import("../api/subscription.api")>(), getInspirationSubscriptionDetail: vi.fn(),
}));
let app: ReturnType<typeof createApp>;
let host: HTMLDivElement;
beforeEach(() => { vi.clearAllMocks(); });
afterEach(() => { app?.unmount(); document.body.innerHTML = ""; });
function mount(source: { hotspotItemId?: string; channelItemId?: string; label?: string }) {
  const props = reactive({ workspaceId: "11", source });
  host = document.createElement("div");
  document.body.append(host);
  app = createApp({ render: () => h(InspirationSourceCard, props) });
  app.mount(host);
  return props;
}
function detail(id: string): InspirationSubscriptionDetail {
  return { itemId: id, title: "订阅标题", channelId: "81", channelKey: "camera", channelName: "摄影",
    inspirationType: "article", contentBody: "完整正文", contentFormat: "text", contentStatus: "ready",
    contentSizeBytes: 12, media: [], coverSourceUrl: "/source.jpg", summary: "已保存来源的摘要" };
}
it("restores a persisted subscription as a preview card", async () => {
  vi.mocked(getInspirationSubscriptionDetail).mockResolvedValue(detail("9223372036854775807"));
  mount({ channelItemId: "9223372036854775807", label: "已保存标题" });
  await vi.waitFor(() => expect(host.textContent).toContain("已保存来源的摘要"));
  expect(host.querySelector('img')?.getAttribute("src")).toBe("/source.jpg");
  expect(host.textContent).not.toContain("选用");
});
it("reads hotspot content through its actual source without adopting", async () => {
  vi.mocked(getHotspotDetail).mockResolvedValue({ item: { id: "71", title: "热点标题", summary: "热点摘要" },
    industries: [], channelOccurrences: [{ id: "9223372036854775806", channelName: "热榜" }] });
  vi.mocked(getHotspotSourceDetail).mockResolvedValue(detail("9223372036854775806"));
  mount({ hotspotItemId: "71", label: "已选热点" });
  await vi.waitFor(() => expect(host.textContent).toContain("热点摘要"));
  host.querySelector<HTMLButtonElement>('button[aria-label="查看灵感详情：热点标题"]')!.click();
  await vi.waitFor(() => expect(document.body.textContent).toContain("完整正文"));
  expect(getHotspotSourceDetail).toHaveBeenCalledWith({ hotspotItemId: "71", channelItemId: "9223372036854775806" });
  expect(document.body.textContent).not.toContain("去创作");
});
it("keeps the saved title on failure and retries detail loading", async () => {
  vi.mocked(getInspirationSubscriptionDetail).mockRejectedValueOnce(new Error("读取失败")).mockResolvedValue(detail("21"));
  mount({ channelItemId: "21", label: "保存的来源" });
  await vi.waitFor(() => expect(host.textContent).toContain("详情暂不可用"));
  expect(host.textContent).toContain("保存的来源");
  host.querySelector<HTMLButtonElement>('button[aria-label="查看灵感详情：保存的来源"]')!.click();
  await vi.waitFor(() => expect(document.body.textContent).toContain("完整正文"));
});
it("ignores old workspace detail and rejects a mismatched source", async () => {
  let resolve!: (value: InspirationSubscriptionDetail) => void;
  vi.mocked(getInspirationSubscriptionDetail).mockReturnValueOnce(new Promise((done) => { resolve = done; }))
    .mockResolvedValueOnce(detail("99"));
  const props = mount({ channelItemId: "21", label: "当前来源" });
  props.workspaceId = "12";
  await nextTick();
  resolve({ ...detail("21"), title: "旧空间标题" });
  await vi.waitFor(() => expect(host.textContent).toContain("详情暂不可用"));
  expect(host.textContent).not.toContain("旧空间标题");
  expect(host.textContent).not.toContain("订阅标题");
});
