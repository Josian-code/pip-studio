import { beforeEach, describe, expect, it, vi } from "vitest";
import { getHotspotDetail, getHotspots } from "../hotspot/api/hotspot.api";
import { apiGet, apiPostJson } from "@/shared/api/request";
import { listCreationSubscriptions, listCreationHotspots, readCreationHotspot, recommendCreationHotspots, recommendCreationSubscriptions } from "./creation-subscription.api";

vi.mock("@/shared/api/request", () => ({ apiGet: vi.fn(), apiPostJson: vi.fn() }));

vi.mock("../hotspot/api/hotspot.api", () => ({
  getHotspotDetail: vi.fn(),
  getHotspots: vi.fn(),
}));

describe("readCreationHotspot", () => {
  beforeEach(() => vi.resetAllMocks());

  it("uses the server's identity and title, not a legacy route label", async () => {
    vi.mocked(getHotspotDetail).mockResolvedValue({
      item: { id: "9223372036854775807", title: "当前标题", platformName: "真实来源" },
      industries: [],
      channelOccurrences: [],
    });
    expect(await readCreationHotspot("9223372036854775807")).toEqual({
      hotspotItemId: "9223372036854775807", title: "当前标题", source: "真实来源",
    });
    expect(getHotspotDetail).toHaveBeenCalledWith({ itemId: "9223372036854775807" });
  });

  it("does not preselect a different record even if the detail endpoint returns one", async () => {
    vi.mocked(getHotspotDetail).mockResolvedValue({
      item: { id: "13", title: "其他热点" }, industries: [], channelOccurrences: [],
    });
    expect(await readCreationHotspot("12")).toBeNull();
  });
});

describe("current creation recommendations", () => {
  it("posts the visible account versions and temporary conditions without putting them in the URL", async () => {
    vi.mocked(apiPostJson).mockResolvedValue([]);
    const payload = {
      workspaceId: "11", expectedIdentityVersion: 2, expectedProfileVersion: 3,
      input: { entry: "creation" as const, creationMode: "social" as const, accountId: "7",
        contentType: "article" as const, intent: "给新手讲跑步",
        requirements: { domain: "健康", topics: ["营养"], writingStyle: "" } },
    };
    await recommendCreationHotspots(payload);
    await recommendCreationSubscriptions(payload);
    expect(apiPostJson).toHaveBeenCalledWith("/inspiration/creation/hotspot/recommendations", payload, { signal: undefined });
    expect(apiPostJson).toHaveBeenCalledWith("/inspiration/creation/subscription/recommendations", payload, { signal: undefined });
  });
});

describe("creation picker directories", () => {
  it("preserves explicit workspace, subscription type, channel, and lossless cursor", async () => {
    const query = { workspaceId: "11", inspirationType: "video", channelId: "9223372036854775807",
      cursorItemId: "9223372036854775806", cursorFeedTime: "2026-10-26T09:00:00", limit: 20 };
    await listCreationSubscriptions(query);
    expect(apiGet).toHaveBeenCalledWith("/inspiration/creation/subscription/page", { query, signal: undefined });
  });

  it("keeps favorite-platform filtering and card previews without accepting rounded IDs", async () => {
    vi.mocked(getHotspots).mockResolvedValue({ items: [
      { id: "9223372036854775807", title: "热点标题", summary: "内容摘要", imageUrl: "/cover.jpg",
        platformName: "知乎", channelName: "热榜", platformLogoUrl: "/logo.svg", publishedAt: "2026-10-26T09:00:00" },
      { id: Number.MAX_SAFE_INTEGER + 1, title: "失真 ID" },
    ], pagination: { hasMore: true, nextOffset: 20, offset: 0, limit: 20, total: 21 } });
    const result = await listCreationHotspots({ platformId: "91", channelKey: "zhihu", industryKey: "tech" });
    expect(getHotspots).toHaveBeenCalledWith(expect.objectContaining({
      platformId: "91", channelKey: "zhihu", industryKey: "tech", followScope: "all",
    }));
    expect(result.items).toEqual([{ hotspotItemId: "9223372036854775807", title: "热点标题", source: "知乎 · 热榜",
      summary: "内容摘要", coverUrl: "/cover.jpg", platformLogoUrl: "/logo.svg", publishedTime: "2026-10-26T09:00:00" }]);
    expect(result.nextOffset).toBe(20);
  });
});
