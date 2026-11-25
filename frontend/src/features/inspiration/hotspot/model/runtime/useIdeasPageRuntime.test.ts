import { createApp, nextTick, type App } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { hotspotSortFilterKey, hotspotSortQueryValue } from "./useIdeasPageRuntime";
import { useIdeasPageRuntime } from "./useIdeasPageRuntime";

const apiMocks = vi.hoisted(() => ({
  fetchHotspotSourceContent: vi.fn(),
  generateHotspotExpansion: vi.fn(),
  getHotspotDetail: vi.fn(),
  getHotspotExpansionSession: vi.fn(),
  getHotspotFilters: vi.fn(),
  getHotspotSourceContentStatus: vi.fn(),
  getHotspotSourceDetail: vi.fn(),
  getHotspotTrend: vi.fn(),
  getHotspots: vi.fn(),
  normalizeHotspotArticlePreview: vi.fn((value) => value),
  normalizeHotspotExpansion: vi.fn((value) => value),
  normalizeHotspotExpansionCreatePayload: vi.fn((value) => value),
  normalizeHotspotTrend: vi.fn((value) => value),
  previewHotspotArticle: vi.fn(),
  refreshHotspots: vi.fn(),
  selectHotspotExpansion: vi.fn(),
}));

vi.mock("../../api", () => apiMocks);

interface MountedRuntime {
  app: App;
  runtime: ReturnType<typeof useIdeasPageRuntime>;
}

describe("useIdeasPageRuntime hotspot query contract", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    apiMocks.getHotspots.mockResolvedValue({
      items: [],
      channels: [],
      pagination: { hasMore: false, limit: 10, nextOffset: 0, offset: 0, total: 0 },
    });
    apiMocks.getHotspotFilters.mockResolvedValue({ channels: [], industries: [] });
    apiMocks.getHotspotDetail.mockReset();
    apiMocks.getHotspotSourceDetail.mockResolvedValue({
      itemId: 501,
      channelId: 11,
      channelKey: "hacker-news",
      channelName: "Hacker News",
      inspirationType: "article",
      title: "OpenAI releases agent workflow",
      summary: "摘要",
      contentFormat: "html",
      contentBody: "<p>正文</p>",
      contentSizeBytes: 12,
      contentStatus: "ready",
      media: [],
    });
    apiMocks.fetchHotspotSourceContent.mockResolvedValue({
      itemId: 501,
      contentStatus: "ready",
      existingContent: true,
      retryAfterSeconds: 0,
      reusedJob: false,
    });
    apiMocks.getHotspotSourceContentStatus.mockResolvedValue({
      itemId: 501,
      contentStatus: "ready",
      retryAfterSeconds: 0,
    });
    apiMocks.getHotspotExpansionSession.mockResolvedValue({
      sessionId: "session-001",
      generationStatus: "completed",
      items: [],
    });
    apiMocks.getHotspotTrend.mockResolvedValue({
      empty: true,
      hotspotKey: "",
      latestPoint: null,
      points: [],
      timeRange: "24h",
      trendStatus: "unknown",
    });
    apiMocks.generateHotspotExpansion.mockReset();
    apiMocks.selectHotspotExpansion.mockReset();
    apiMocks.previewHotspotArticle.mockReset();
    apiMocks.refreshHotspots.mockResolvedValue({
      cacheUpdatedCount: 4,
      failedCount: 1,
      jobId: 701,
      jobStatus: "queued",
      message: "热点刷新任务已提交",
      partial: true,
      channelCount: 12,
      trendPointCount: 18,
    });
  });

  afterEach(() => {
    document.body.innerHTML = "";
    vi.restoreAllMocks();
  });

  it("maps every visible sort value to the unified heat score contract", () => {
    expect(hotspotSortQueryValue("")).toBe("heatScore");
    expect(hotspotSortQueryValue("heat-change")).toBe("heatScore");
    expect(hotspotSortQueryValue("publish-time")).toBe("heatScore");
    expect(hotspotSortQueryValue("heat-score")).toBe("heatScore");
    expect(hotspotSortQueryValue("topic-count")).toBe("heatScore");
  });

  it("maps every backend sort value back to the unified heat score filter", () => {
    expect(hotspotSortFilterKey("")).toBe("heat-score");
    expect(hotspotSortFilterKey("heatChange")).toBe("heat-score");
    expect(hotspotSortFilterKey("publishTime")).toBe("heat-score");
    expect(hotspotSortFilterKey("heatScore")).toBe("heat-score");
    expect(hotspotSortFilterKey("topicCoverage")).toBe("heat-score");
  });

  it("uses the followed channel as the initial hotspot source", () => {
    const { app, runtime } = mountRuntime({ initialChannelKey: "douyin-hot" });

    try {
      expect(runtime.activeChannel.value).toBe("douyin-hot");
    } finally {
      app.unmount();
    }
  });

  it("loads the global hotlist by current heat by default", async () => {
    const { app } = mountRuntime();

    try {
      await flushRuntimePromises();
      expect(apiMocks.getHotspots).toHaveBeenCalledWith(
        expect.objectContaining({
          channelKey: "all",
          limit: 30,
          platformKey: "",
          sort: "heatScore",
        })
      );
    } finally {
      app.unmount();
    }
  });

  it("starts the global hotlist request without waiting for filter metadata", async () => {
    const filters = deferredValue<Awaited<ReturnType<typeof apiMocks.getHotspotFilters>>>();
    apiMocks.getHotspotFilters.mockReturnValueOnce(filters.promise);
    const { app } = mountRuntime();

    try {
      await nextTick();
      await Promise.resolve();
      expect(apiMocks.getHotspots).toHaveBeenCalledTimes(1);

      filters.resolve({ channels: [], industries: [] });
      await flushRuntimePromises();
    } finally {
      app.unmount();
    }
  });

  it("loads the next 30 hotspots when the user scrolls near the list end", async () => {
    apiMocks.getHotspots
      .mockResolvedValueOnce({
        items: Array.from({ length: 30 }, (_, index) => ({
          id: index + 1,
          title: `热点 ${index + 1}`,
        })),
        channels: [],
        pagination: { hasMore: true, limit: 30, nextOffset: 30, offset: 0, total: 31 },
      })
      .mockResolvedValueOnce({
        items: [{ id: 31, title: "热点 31" }],
        channels: [],
        pagination: { hasMore: false, limit: 30, nextOffset: 31, offset: 30, total: 31 },
      });
    vi.spyOn(window, "requestAnimationFrame").mockImplementation((callback) => {
      queueMicrotask(() => callback(0));
      return 1;
    });
    const { app, runtime } = mountRuntime();

    try {
      await flushRuntimePromises();
      const loader = document.createElement("div");
      vi.spyOn(loader, "getBoundingClientRect").mockReturnValue({
        bottom: 120,
        height: 20,
        left: 0,
        right: 100,
        top: 100,
        width: 100,
        x: 0,
        y: 100,
        toJSON: () => ({}),
      });
      runtime.loaderRef.value = loader;

      window.dispatchEvent(new WheelEvent("wheel"));
      await flushRuntimePromises();

      expect(apiMocks.getHotspots).toHaveBeenLastCalledWith(
        expect.objectContaining({
          limit: 30,
          offset: 30,
          sort: "heatScore",
        })
      );
      expect(runtime.state.items).toHaveLength(31);
      expect(runtime.state.pagination.hasMore).toBe(false);
    } finally {
      app.unmount();
    }
  });

  it("bounds long browsing and restores an evicted page only while scrolling back", async () => {
    apiMocks.getHotspots.mockImplementation(async ({ offset = 0 }) => ({
      items: Array.from({ length: 30 }, (_, index) => ({ id: offset + index + 1, title: `热点 ${offset + index + 1}` })),
      pagination: { offset, limit: 30, nextOffset: offset + 30, hasMore: true, total: 1000 },
    }));
    vi.spyOn(window, "requestAnimationFrame").mockImplementation((callback) => {
      queueMicrotask(() => callback(0));
      return 1;
    });
    const { app, runtime } = mountRuntime();
    let loaderTop = 100;
    try {
      await flushRuntimePromises();
      const loader = document.createElement("div");
      vi.spyOn(loader, "getBoundingClientRect").mockImplementation(() => ({
        top: loaderTop, bottom: loaderTop + 20, height: 20, width: 100, left: 0, right: 100,
        x: 0, y: loaderTop, toJSON: () => ({}),
      }));
      runtime.loaderRef.value = loader;
      for (let page = 0; page < 10; page++) {
        window.dispatchEvent(new WheelEvent("wheel"));
        await flushRuntimePromises();
      }
      expect(runtime.state.items).toHaveLength(300);
      expect(runtime.state.items[0]?.id).toBe(31);
      const requests = apiMocks.getHotspots.mock.calls.length;
      await runtime.onHotspotWindowChange([31, 32]);
      expect(apiMocks.getHotspots).toHaveBeenCalledTimes(requests);
      loaderTop = 10000;
      document.documentElement.scrollTop = 4000;
      document.documentElement.dispatchEvent(new Event("scroll"));
      document.documentElement.scrollTop = 3000;
      document.documentElement.dispatchEvent(new Event("scroll"));
      await runtime.onHotspotWindowChange([31, 32]);
      expect(apiMocks.getHotspots).toHaveBeenLastCalledWith(expect.objectContaining({ offset: 0 }));
      expect(runtime.state.items).toHaveLength(300);
      expect(runtime.state.items[0]?.id).toBe(1);
      expect(runtime.state.pagination.nextOffset).toBe(300);
    } finally {
      app.unmount();
      document.documentElement.scrollTop = 0;
    }
  });

  it("uses a followed platform as an independent hotspot filter", async () => {
    const { app, runtime } = mountRuntime({ initialPlatformKey: "weibo" });

    try {
      await flushRuntimePromises();
      expect(apiMocks.getHotspots).toHaveBeenCalledWith(
        expect.objectContaining({
          platformKey: "weibo",
          channelKey: "all",
        })
      );
    } finally {
      app.unmount();
    }
  });

  it("prefers platform and channel IDs for authoritative snapshot views", async () => {
    apiMocks.getHotspotFilters.mockResolvedValue({
      channels: [
        {
          channelId: 501,
          enabled: true,
          key: "weibo-hot",
          label: "微博热搜",
          platformId: 301,
          platformKey: "weibo",
          platformName: "微博",
          primaryHotlist: true,
        },
      ],
      industries: [],
    });
    const platformRuntime = mountRuntime({ initialPlatformId: 301 });

    try {
      await flushRuntimePromises();
      expect(apiMocks.getHotspots).toHaveBeenCalledWith(
        expect.objectContaining({
          channelId: 501,
          channelKey: "",
          platformId: 301,
          platformKey: "",
        })
      );
    } finally {
      platformRuntime.app.unmount();
    }

    vi.clearAllMocks();
    apiMocks.getHotspots.mockResolvedValue({
      items: [],
      channels: [],
      pagination: { hasMore: false, limit: 10, nextOffset: 0, offset: 0, total: 0 },
    });
    apiMocks.getHotspotFilters.mockResolvedValue({
      channels: [
        {
          channelId: 501,
          enabled: true,
          key: "weibo-hot",
          label: "微博热搜",
          platformId: 301,
          platformKey: "weibo",
          platformName: "微博",
          primaryHotlist: true,
        },
      ],
      industries: [],
    });
    const channelRuntime = mountRuntime({ initialChannelId: 501 });

    try {
      await flushRuntimePromises();
      expect(apiMocks.getHotspots).toHaveBeenCalledWith(
        expect.objectContaining({
          channelId: 501,
          channelKey: "",
          platformKey: "",
        })
      );
    } finally {
      channelRuntime.app.unmount();
    }
  });

  it("selects the primary hotlist channel when a platform is selected", async () => {
    apiMocks.getHotspotFilters.mockResolvedValueOnce({
      channels: [
        {
          channelId: 501,
          key: "weibo-hot",
          label: "微博 · 实时热搜",
          platformId: 301,
          platformKey: "weibo",
          platformName: "微博",
          primaryHotlist: true,
          region: "domestic",
        },
        {
          channelId: 502,
          key: "weibo-entertainment",
          label: "文娱热榜",
          platformId: 301,
          platformKey: "weibo",
          platformName: "微博",
          region: "domestic",
        },
      ],
      industries: [],
    });
    const replace = vi.fn();
    const { app, runtime } = mountRuntime({ router: { replace } });

    try {
      await flushRuntimePromises();
      expect(runtime.platformOptions.value.map((item) => item.label)).toEqual([
        "全部平台",
        "微博",
      ]);

      await runtime.switchPlatform("platform:301");
      expect(replace).toHaveBeenLastCalledWith({
        path: "/ideas",
        query: {
          channelId: 501,
          platformId: 301,
          type: "hotlist",
        },
      });
      expect(runtime.platformChannelOptions.value.map((item) => item.label)).toEqual([
        "实时热搜",
        "文娱热榜",
      ]);
      expect(runtime.activeChannel.value).toBe("channel:501");
      expect(apiMocks.getHotspots).toHaveBeenLastCalledWith(
        expect.objectContaining({
          channelId: 501,
          limit: 30,
          platformId: 301,
          sort: "heatScore",
        })
      );

      await runtime.switchChannel("channel:502");
      expect(replace).toHaveBeenLastCalledWith({
        path: "/ideas",
        query: {
          channelId: 502,
          platformId: 301,
          type: "hotlist",
        },
      });
    } finally {
      app.unmount();
    }
  });

  it("synchronizes route filters without recreating the runtime", async () => {
    apiMocks.getHotspotFilters.mockResolvedValueOnce({
      channels: [
        {
          channelId: 501,
          key: "weibo-hot",
          label: "实时热搜",
          platformId: 301,
          platformKey: "weibo",
          platformName: "微博",
          primaryHotlist: true,
          region: "domestic",
        },
      ],
      industries: [],
    });
    const { app, runtime } = mountRuntime();

    try {
      await flushRuntimePromises();
      apiMocks.getHotspots.mockClear();

      await expect(runtime.syncRouteFilters({ channelId: 501, platformId: 301 })).resolves.toBe(true);
      expect(runtime.activeChannel.value).toBe("channel:501");
      expect(runtime.activePlatform.value).toBe("platform:301");
      expect(apiMocks.getHotspots).toHaveBeenLastCalledWith(
        expect.objectContaining({
          channelId: 501,
          platformId: 301,
        })
      );

      apiMocks.getHotspots.mockClear();
      await expect(runtime.syncRouteFilters({ channelId: 501, platformId: 301 })).resolves.toBe(false);
      expect(apiMocks.getHotspots).not.toHaveBeenCalled();
    } finally {
      app.unmount();
    }
  });

  it("falls back to all hotlists when an external route references a disabled channel", async () => {
    apiMocks.getHotspotFilters.mockResolvedValueOnce({
      channels: [
        {
          channelId: 501,
          key: "weibo-hot",
          label: "实时热搜",
          platformId: 301,
          platformKey: "weibo",
          platformName: "微博",
          primaryHotlist: true,
          region: "domestic",
        },
      ],
      industries: [],
    });
    const replace = vi.fn();
    const { app, runtime } = mountRuntime({ router: { replace } });

    try {
      await flushRuntimePromises();
      apiMocks.getHotspots.mockClear();
      replace.mockClear();

      await expect(runtime.syncRouteFilters({ channelId: 999, platformId: 888 })).resolves.toBe(true);

      expect(runtime.activeChannel.value).toBe("all");
      expect(runtime.activePlatform.value).toBe("all");
      expect(replace).toHaveBeenLastCalledWith({
        path: "/ideas",
        query: {
          type: "hotlist",
        },
      });
      expect(apiMocks.getHotspots).toHaveBeenLastCalledWith(
        expect.objectContaining({
          channelId: undefined,
          platformId: undefined,
        })
      );
    } finally {
      app.unmount();
    }
  });

  it("labels heat signals from grounded source data without treating relative time as heat", () => {
    const { app, runtime } = mountRuntime();

    try {
      expect(
        runtime.heatLabel({
          rawHeatText: "128 points",
          rawHeatValue: 128,
          heatScore: 65.3112,
          rankNo: 3,
        })
      ).toBe("128 points");
      expect(
        runtime.heatSourceLabel({
          rawHeatText: "128 points",
          rawHeatValue: 128,
          heatScore: 65.3112,
          rankNo: 3,
        })
      ).toBe("原始热度");
      expect(
        runtime.heatLabel({
          rawHeatText: "3分钟前",
          rawHeatValue: 3,
          heatScore: 65.3112,
          rankNo: 3,
        })
      ).toBe("#3");
      expect(
        runtime.heatSourceLabel({
          rawHeatText: "3分钟前",
          rawHeatValue: 3,
          heatScore: 65.3112,
          rankNo: 3,
        })
      ).toBe("来源排名");
      expect(runtime.heatSourceLabel({ heatScore: 65.3112 })).toBe("热度分");
    } finally {
      app.unmount();
    }
  });

  it("loads hotspot detail into runtime state for the selected news item", async () => {
    apiMocks.getHotspotDetail.mockResolvedValue({
      item: {
        id: 101,
        title: "OpenAI releases agent workflow",
      },
      industries: [{ key: "ai", label: "AI", confidence: 0.94, evidence: "模型发布" }],
      channelOccurrences: [{
        id: 501,
        channelKey: "hacker-news",
        channelName: "Hacker News",
        contentAvailable: true,
        latestRank: 1,
      }],
      topic: { id: 301, title: "OpenAI agent workflow", channelCoverageCount: 2 },
    });
    apiMocks.getHotspotTrend.mockResolvedValueOnce({
      empty: false,
      hotspotKey: "hotspot:101",
      latestPoint: { capturedAt: "2026-07-01T08:15:00", rank: 1, heatScore: 0.9 },
      points: [{ capturedAt: "2026-07-01T08:15:00", rank: 1, heatScore: 0.9 }],
      timeRange: "24h",
      trendStatus: "rising",
    });
    const { runtime } = mountRuntime();

    await runtime.openHotspotDetail(
      {
        id: 101,
        title: "OpenAI releases agent workflow",
        url: "https://www.uefa.com/news/1000--statement-on-behalf-of-uefa",
      },
      "global"
    );

    expect(apiMocks.getHotspotDetail).toHaveBeenCalledWith({ itemId: 101 });
    expect(apiMocks.getHotspotTrend).toHaveBeenCalledWith({
      itemId: 101,
      rankScope: "global",
      timeRange: "24h",
    });
    expect(runtime.state.hotspotDetailOpen).toBe(true);
    expect(runtime.state.hotspotDetailLoading).toBe(false);
    expect(runtime.state.hotspotDetail?.industries).toHaveLength(1);
    expect(runtime.state.hotspotDetail?.channelOccurrences).toHaveLength(1);
    expect(runtime.state.hotspotTrend?.points).toHaveLength(1);
    await flushRuntimePromises();
    expect(apiMocks.getHotspotSourceDetail).toHaveBeenCalledWith({
      channelItemId: 501,
      hotspotItemId: 101,
    });
    expect(runtime.state.hotspotSourceDetail?.contentBody).toContain("正文");
  });

  it("opens the first source even when a different channel item was clicked", async () => {
    apiMocks.getHotspotDetail.mockResolvedValue({
      item: { id: 101, channelItemId: 501, title: "平台渠道热点" },
      industries: [],
      channelOccurrences: [
        { id: 501, channelKey: "other", channelName: "其他热榜", contentAvailable: false },
        { id: 502, channelKey: "github-trending", channelName: "GitHub Trending", contentAvailable: true },
      ],
    });
    const { app, runtime } = mountRuntime({ initialChannelId: 11, initialPlatformId: 1011 });

    try {
      await runtime.openHotspotDetail({
        id: 101,
        channelItemId: 502,
        channelKey: "github-trending",
        title: "平台渠道热点",
      }, "channel");
      await flushRuntimePromises();

      expect(apiMocks.getHotspotSourceDetail).toHaveBeenCalledWith({
        channelItemId: 501,
        hotspotItemId: 101,
      });
      expect(runtime.state.hotspotSourceItemId).toBe(501);
    } finally {
      app.unmount();
    }
  });

  it("opens the first source even when another source matches the active channel", async () => {
    apiMocks.getHotspotFilters.mockResolvedValueOnce({
      channels: [{
        channelId: 11,
        enabled: true,
        key: "github-trending",
        label: "GitHub Trending",
        platformId: 1011,
        platformKey: "github",
        platformName: "GitHub",
        primaryHotlist: true,
      }],
      industries: [],
    });
    apiMocks.getHotspotDetail.mockResolvedValue({
      item: { id: 101, channelItemId: 501, title: "共振热点" },
      industries: [],
      channelOccurrences: [
        { id: 501, channelId: 99, channelKey: "hacker-news", channelName: "Hacker News", contentAvailable: true },
        { id: 502, channelId: 11, channelKey: "github-trending", channelName: "GitHub Trending", contentAvailable: true },
      ],
    });
    const { app, runtime } = mountRuntime({ initialChannelId: 11, initialPlatformId: 1011 });

    try {
      await flushRuntimePromises();
      await runtime.openHotspotDetail({
        id: 101,
        channelKey: "hacker-news",
        title: "共振热点",
      }, "channel");
      await flushRuntimePromises();

      expect(apiMocks.getHotspotSourceDetail).toHaveBeenCalledWith({
        channelItemId: 501,
        hotspotItemId: 101,
      });
      expect(runtime.state.hotspotSourceItemId).toBe(501);
    } finally {
      app.unmount();
    }
  });

  it("uses the normalized Feed summary without submitting page extraction", async () => {
    apiMocks.getHotspotDetail.mockResolvedValue({
      item: { id: 101, title: "知乎热点" },
      industries: [],
      channelOccurrences: [{ id: 501, channelKey: "zhihu-hot", channelName: "知乎热榜" }],
    });
    apiMocks.getHotspotSourceDetail.mockResolvedValueOnce({
      itemId: 501,
      channelId: 11,
      channelKey: "zhihu-hot",
      channelName: "知乎热榜",
      inspirationType: "article",
      title: "知乎热点",
      summary: "只有摘要",
      contentBody: "只有摘要",
      contentFormat: "text",
      contentSizeBytes: 12,
      contentStatus: "ready",
      contentSource: "feed-summary",
      canonicalUrl: "https://www.zhihu.com/question/501",
      media: [],
    });
    const { app, runtime } = mountRuntime();

    try {
      await runtime.openHotspotDetail({ id: 101, title: "知乎热点" }, "global");

      await vi.waitFor(() => expect(runtime.state.hotspotSourceDetail?.contentBody).toBe("只有摘要"));
      expect(apiMocks.fetchHotspotSourceContent).not.toHaveBeenCalled();
    } finally {
      app.unmount();
    }
  });

  it("always loads the normalized hotspot trend from platform channel entries", async () => {
    apiMocks.getHotspotDetail.mockResolvedValue({
      item: { id: 101, title: "渠道热点" },
      industries: [],
      channelOccurrences: [],
    });
    const { runtime } = mountRuntime({ initialChannelId: 11, initialPlatformId: 1011 });

    await runtime.openHotspotDetail(
      {
        id: 101,
        channelItemId: 201,
        channelKey: "weibo-hot",
        title: "渠道热点",
      },
      "channel"
    );

    expect(apiMocks.getHotspotTrend).toHaveBeenCalledWith({
      channelKey: "weibo-hot",
      itemId: 101,
      rankScope: "channel",
      timeRange: "24h",
    });
  });

  it("keeps hotspot list cache metadata in runtime state", async () => {
    apiMocks.getHotspots.mockResolvedValueOnce({
      cacheStatus: "fallback",
      partial: true,
      failedChannels: [{ channelKey: "bbc-world", errorMessage: "upstream timeout" }],
      refreshRecommended: true,
      nextRefreshAt: "2026-07-05T10:05:00",
      rateLimited: true,
      cooldownSeconds: 120,
      retryAfterAt: "2026-07-05T10:07:00",
      channelHealthSummary: { channelCount: 10, failedCount: 1 },
      items: [{ id: 101, title: "OpenAI releases agent workflow" }],
      channels: [],
      pagination: { hasMore: false, limit: 10, nextOffset: 1, offset: 0, total: 1 },
    });

    const { app, runtime } = mountRuntime();

    try {
      await flushRuntimePromises();

      expect(runtime.state.hotspotCacheStatus).toBe("fallback");
      expect(runtime.state.hotspotPartial).toBe(true);
      expect(runtime.state.hotspotFailedChannels).toEqual([
        { channelKey: "bbc-world", errorMessage: "upstream timeout" },
      ]);
      expect(runtime.state.hotspotRefreshRecommended).toBe(true);
      expect(runtime.state.hotspotNextRefreshAt).toBe("2026-07-05T10:05:00");
      expect(runtime.state.hotspotRateLimited).toBe(true);
      expect(runtime.state.hotspotCooldownSeconds).toBe(120);
      expect(runtime.state.hotspotRetryAfterAt).toBe("2026-07-05T10:07:00");
      expect(runtime.state.hotspotChannelHealthSummary).toEqual({ channelCount: 10, failedCount: 1 });
    } finally {
      app.unmount();
    }
  });

  it("refreshes only the visible hotspot list and preserves already loaded items", async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date("2026-07-21T10:00:00+08:00"));
    apiMocks.getHotspots
      .mockResolvedValueOnce({
        items: [
          { id: 1, title: "热点 1" },
          { id: 2, title: "热点 2" },
        ],
        nextRefreshAt: "2026-07-21T02:00:06.000Z",
        pagination: { hasMore: false, limit: 30, nextOffset: 2, offset: 0, total: 2 },
      })
      .mockResolvedValueOnce({
        items: [
          { id: 3, title: "热点 3" },
          { id: 1, title: "热点 1 已更新" },
        ],
        nextRefreshAt: "2026-07-21T02:01:00.000Z",
        pagination: { hasMore: false, limit: 30, nextOffset: 2, offset: 0, total: 3 },
      });

    const { app, runtime } = mountRuntime();

    try {
      await flushRuntimePromises();
      expect(apiMocks.getHotspots).toHaveBeenCalledTimes(1);

      await vi.advanceTimersByTimeAsync(7_000);
      await flushRuntimePromises();

      expect(apiMocks.getHotspots).toHaveBeenCalledTimes(2);
      expect(runtime.state.items.map((item) => item.id)).toEqual([3, 1, 2]);
      expect(runtime.state.items[1]?.title).toBe("热点 1 已更新");
    } finally {
      app.unmount();
      vi.useRealTimers();
    }
  });

  it("shows hotspot list load failures with business context and backend detail", async () => {
    apiMocks.getHotspots.mockRejectedValueOnce(
      Object.assign(new Error("未知错误"), {
        data: {
          message: "热点来源缓存读取失败",
        },
      })
    );
    const { app, runtime } = mountRuntime();

    try {
      await flushRuntimePromises();

      expect(runtime.state.error).toBe("灵感加载失败：热点来源缓存读取失败");
    } finally {
      app.unmount();
    }
  });

  it("queries hotspots by the selected publication time range", async () => {
    const { app, runtime } = mountRuntime();

    try {
      await flushRuntimePromises();
      apiMocks.getHotspots.mockClear();

      await runtime.submitSearch({
        start: "2026-07-20T08:00:00",
        end: "2026-07-21T08:00:00",
      });
      expect(apiMocks.getHotspots).toHaveBeenLastCalledWith(expect.objectContaining({
        publishedStart: "2026-07-20T08:00:00",
        publishedEnd: "2026-07-21T08:00:00",
      }));

      apiMocks.getHotspots.mockClear();
      await runtime.submitSearch({ start: "", end: "" });
      expect(apiMocks.getHotspots).toHaveBeenLastCalledWith(expect.objectContaining({
        publishedStart: undefined,
        publishedEnd: undefined,
      }));
    } finally {
      app.unmount();
    }
  });

  it("does not apply a second client-side publication-time filter", async () => {
    apiMocks.getHotspots
      .mockResolvedValueOnce({
        items: [],
        pagination: { hasMore: false, limit: 30, nextOffset: 0, offset: 0, total: 0 },
      })
      .mockResolvedValueOnce({
        items: [{ id: 101, publishedAt: "2026-07-01T08:00:00Z", title: "持续在榜的热点" }],
        pagination: { hasMore: false, limit: 30, nextOffset: 1, offset: 0, total: 1 },
      });
    const { app, runtime } = mountRuntime();

    try {
      await flushRuntimePromises();
      await runtime.submitSearch({ start: "2026-07-20T08:00:00", end: "2026-07-21T08:00:00" });

      expect(apiMocks.getHotspots).toHaveBeenLastCalledWith(expect.objectContaining({
        publishedStart: "2026-07-20T08:00:00",
        publishedEnd: "2026-07-21T08:00:00",
      }));
      expect(runtime.filteredItems.value.map((item) => item.id)).toEqual([101]);
      expect(runtime.hasItems.value).toBe(true);
    } finally {
      app.unmount();
    }
  });

  it("allows clearing the publication range while the previous request is loading", async () => {
    const rangeRequest = deferredValue<Awaited<ReturnType<typeof apiMocks.getHotspots>>>();
    const allRequest = deferredValue<Awaited<ReturnType<typeof apiMocks.getHotspots>>>();
    apiMocks.getHotspots
      .mockResolvedValueOnce({
        items: [],
        pagination: { hasMore: false, limit: 30, nextOffset: 0, offset: 0, total: 0 },
      })
      .mockImplementationOnce(() => rangeRequest.promise)
      .mockImplementationOnce(() => allRequest.promise);
    const { app, runtime } = mountRuntime();

    try {
      await flushRuntimePromises();
      const selectRange = runtime.submitSearch({ start: "2026-07-20T08:00:00", end: "2026-07-21T08:00:00" });
      await flushRuntimePromises();
      const clearRange = runtime.submitSearch({ start: "", end: "" });
      await flushRuntimePromises();

      expect(apiMocks.getHotspots).toHaveBeenLastCalledWith(expect.objectContaining({
        publishedStart: undefined,
        publishedEnd: undefined,
      }));
      allRequest.resolve({
        items: [{ id: 202, title: "全部热点" }],
        pagination: { hasMore: false, limit: 30, nextOffset: 1, offset: 0, total: 1 },
      });
      await clearRange;
      rangeRequest.resolve({
        items: [{ id: 101, title: "范围内热点" }],
        pagination: { hasMore: false, limit: 30, nextOffset: 1, offset: 0, total: 1 },
      });
      await selectRange;

      expect(runtime.state.items.map((item) => item.id)).toEqual([202]);
      expect(runtime.state.loading).toBe(false);
    } finally {
      app.unmount();
    }
  });

  it("does not let an older search response overwrite the latest keyword results", async () => {
    const oldSearchRequest = deferredValue<Awaited<ReturnType<typeof apiMocks.getHotspots>>>();
    const latestSearchRequest = deferredValue<Awaited<ReturnType<typeof apiMocks.getHotspots>>>();
    apiMocks.getHotspots
      .mockResolvedValueOnce({
        items: [],
        pagination: { hasMore: false, limit: 30, nextOffset: 0, offset: 0, total: 0 },
      })
      .mockImplementationOnce(() => oldSearchRequest.promise)
      .mockImplementationOnce(() => latestSearchRequest.promise);
    const { app, runtime } = mountRuntime();

    try {
      await flushRuntimePromises();
      const oldSearch = runtime.submitSearch({ keyword: "旧关键词" });
      await flushRuntimePromises();
      const latestSearch = runtime.submitSearch({ keyword: "新关键词" });
      await flushRuntimePromises();

      latestSearchRequest.resolve({
        items: [{ id: 302, title: "新关键词热点" }],
        pagination: { hasMore: false, limit: 30, nextOffset: 1, offset: 0, total: 1 },
      });
      await latestSearch;
      oldSearchRequest.resolve({
        items: [{ id: 301, title: "旧关键词热点" }],
        pagination: { hasMore: false, limit: 30, nextOffset: 1, offset: 0, total: 1 },
      });
      await oldSearch;

      expect(runtime.state.items.map((item) => item.id)).toEqual([302]);
      expect(runtime.filteredItems.value.map((item) => item.id)).toEqual([302]);
    } finally {
      app.unmount();
    }
  });

  it("keeps hotspot detail open when trend loading fails", async () => {
    apiMocks.getHotspotDetail.mockResolvedValue({
      item: {
        id: 101,
        title: "OpenAI releases agent workflow",
      },
      industries: [],
      channelOccurrences: [],
    });
    apiMocks.getHotspotTrend.mockRejectedValueOnce(new Error("trend cache unavailable"));
    const notify = {
      error: vi.fn(),
      info: vi.fn(),
    };
    const { app, runtime } = mountRuntime({ notify });

    try {
      await runtime.openHotspotDetail({
        id: 101,
        title: "OpenAI releases agent workflow",
      });

      expect(runtime.state.hotspotDetailOpen).toBe(true);
      expect(runtime.state.hotspotDetail?.item.title).toBe("OpenAI releases agent workflow");
      expect(runtime.state.hotspotTrendLoading).toBe(false);
      expect(runtime.state.hotspotTrendError).toBe("趋势加载失败");
      expect(notify.error).not.toHaveBeenCalledWith("趋势加载失败");
    } finally {
      app.unmount();
    }
  });

  it("previews article references from the selected hotspot detail", async () => {
    const notify = {
      error: vi.fn(),
      info: vi.fn(),
    };
    apiMocks.getHotspotDetail.mockResolvedValue({
      item: {
        id: 101,
        title: "OpenAI releases agent workflow",
        url: "https://example.com/a",
      },
      industries: [],
      channelOccurrences: [],
    });
    apiMocks.previewHotspotArticle.mockResolvedValue({
      itemId: 101,
      title: "OpenAI releases agent workflow",
      summary: "摘要",
      excerpts: ["片段 A"],
      riskTips: ["核对原文事实"],
      extractStatus: "success",
      extractConfidence: 0.91,
      cacheStatus: "miss",
      saved: false,
    });
    const { app, runtime } = mountRuntime({ notify });

    try {
      await runtime.openHotspotDetail({
        id: 101,
        title: "OpenAI releases agent workflow",
        url: "https://example.com/a",
      });
      const preview = await runtime.previewHotspotArticle();

      expect(apiMocks.previewHotspotArticle).toHaveBeenCalledWith({
        itemId: 101,
        workspaceScoped: false,
      });
      expect(preview?.summary).toBe("摘要");
      expect(runtime.state.hotspotArticlePreviewLoading).toBe(false);
    } finally {
      app.unmount();
    }
  });

  it("refreshes hotspot list from existing backend data without submitting collection", async () => {
    const notify = {
      error: vi.fn(),
      info: vi.fn(),
    };
    const { app, runtime } = mountRuntime({ notify });

    try {
      await flushRuntimePromises();
      apiMocks.getHotspots.mockClear();
      apiMocks.getHotspots.mockResolvedValueOnce({
        items: [{ id: 201, title: "Fresh cached hotspot", type: "news" }],
        channels: [],
        cacheStatus: "fresh",
        pagination: { hasMore: false, limit: 10, nextOffset: 0, offset: 0, total: 1 },
      });

      await runtime.refreshHotspots();

      expect(apiMocks.refreshHotspots).not.toHaveBeenCalled();
      expect(apiMocks.getHotspots).toHaveBeenCalledTimes(1);
      expect(runtime.state.hotspotRefreshLoading).toBe(false);
      expect(runtime.state.hotspotLastRefreshSummary).toMatchObject({
        cacheStatus: "fresh",
        refreshedFrom: "local_read",
        itemCount: 1,
      });
      expect(runtime.state.items).toHaveLength(1);
      expect(notify.info).toHaveBeenCalledWith("热点列表已更新");
    } finally {
      app.unmount();
    }
  });

  it("loads, submits, and selects personalized hotspot expansions", async () => {
    const pushedRoutes: unknown[] = [];
    const notify = {
      error: vi.fn(),
      info: vi.fn(),
    };
    apiMocks.generateHotspotExpansion.mockResolvedValue({
      sessionId: "session-001",
      generationStatus: "completed",
      jobId: 702,
      items: [
        {
          sessionItemId: 1,
          topicTitle: "AI Agent 会改写内容团队分工吗",
          contentForm: "公众号文章",
          coreViewpoint: "Agent 会先改变内容生产协作方式。",
        },
      ],
    });
    apiMocks.selectHotspotExpansion.mockResolvedValue({
      sourceType: "hotspot_expansion",
      hotspotItemId: 101,
      title: "AI Agent 会改写内容团队分工吗",
      contentForm: "公众号文章",
      outline: ["现象", "影响"],
      coreViewpoint: "Agent 会先改变内容生产协作方式。",
      referenceLinks: ["https://example.com/a"],
      riskTips: ["避免夸大"],
      targetPlatformKey: "wechat",
    });
    const { app, runtime } = mountRuntime({
      notify,
      router: {
        push: (target) => {
          pushedRoutes.push(target);
        },
      },
    });

    try {
      await runtime.openHotspotExpansion({
        id: 101,
        title: "OpenAI releases agent workflow",
      });
      expect(runtime.state.hotspotExpansions).toEqual([]);

      await runtime.generateHotspotExpansion({
        contentForm: "公众号文章",
        force: true,
        item: {
          id: 101,
          title: "OpenAI releases agent workflow",
        },
        targetPlatformKey: "wechat",
      });
      await runtime.selectHotspotExpansionItem({ sessionId: "session-001", sessionItemId: 1 });

      expect(apiMocks.generateHotspotExpansion).toHaveBeenCalledWith({
        angleCount: 6,
        contentForm: "公众号文章",
        force: true,
        itemId: 101,
        targetPlatformKey: "wechat",
      });
      expect(runtime.state.hotspotExpansions[0]?.sessionId).toBe("session-001");
      expect(apiMocks.selectHotspotExpansion).toHaveBeenCalledWith({ sessionId: "session-001", sessionItemId: 1 });
      const selectedExpansion = runtime.state.hotspotExpansions.find((expansion) => expansion.sessionId === "session-001");
      expect(selectedExpansion?.items[0]?.selected).toBe(true);
      expect(pushedRoutes).toEqual([]);
      expect(notify.info).toHaveBeenCalledWith("选题已保存到热点灵感");
    } finally {
      app.unmount();
    }
  });

  it("opens personalized hotspot expansion by business identity without loading history", async () => {
    const notify = {
      error: vi.fn(),
      info: vi.fn(),
    };
    const { app, runtime } = mountRuntime({ notify });

    try {
      await runtime.openHotspotExpansion({
        hotspotKey: "hotspot:openai",
        channelKey: "hacker-news-top",
        title: "OpenAI releases agent workflow",
        url: "https://example.com/openai-agent",
      });

      expect(runtime.state.hotspotExpansions).toEqual([]);
      expect(notify.info).not.toHaveBeenCalledWith("这个热点暂时不能拓展");
    } finally {
      app.unmount();
    }
  });

  it("polls generated hotspot expansion until the completed result is visible", async () => {
    vi.useFakeTimers();
    const notify = {
      error: vi.fn(),
      info: vi.fn(),
    };
    apiMocks.generateHotspotExpansion.mockResolvedValue({
      sessionId: "session-001",
      generationStatus: "queued",
      jobId: 702,
      items: [],
    });
    apiMocks.getHotspotExpansionSession.mockResolvedValue({
      sessionId: "session-001",
      generationStatus: "completed",
      jobId: 702,
      items: [
        {
          sessionItemId: 1,
          topicTitle: "Agent 工作流的内容团队机会",
          contentForm: "公众号文章",
          coreViewpoint: "Agent 会先改变团队协作和选题生产方式。",
        },
      ],
    });
    const { app, runtime } = mountRuntime({ notify });

    try {
      await runtime.generateHotspotExpansion({
        contentForm: "公众号文章",
        item: {
          id: 101,
          title: "OpenAI releases agent workflow",
        },
        targetPlatformKey: "wechat",
      });

      expect(runtime.state.hotspotExpansions[0]?.generationStatus).toBe("queued");

      await vi.runOnlyPendingTimersAsync();
      await nextTick();

      expect(apiMocks.getHotspotExpansionSession).toHaveBeenCalledWith({ sessionId: "session-001" });
      expect(runtime.state.hotspotExpansions[0]?.generationStatus).toBe("completed");
      expect(runtime.state.hotspotExpansions[0]?.items[0]?.topicTitle).toBe("Agent 工作流的内容团队机会");
    } finally {
      app.unmount();
      vi.useRealTimers();
    }
  });

  it("does not poll hotspot expansion session when generation is rate limited", async () => {
    vi.useFakeTimers();
    apiMocks.generateHotspotExpansion.mockResolvedValue({
      sessionId: "session-001",
      generationStatus: "rate_limited",
      rateLimited: true,
      cooldownSeconds: 43,
      retryAfterAt: "2026-07-06T11:10:00",
      items: [],
    });
    const { app, runtime } = mountRuntime();

    try {
      await runtime.generateHotspotExpansion({
        contentForm: "公众号文章",
        item: {
          id: 101,
          title: "OpenAI releases agent workflow",
        },
        targetPlatformKey: "wechat",
      });

      expect(runtime.state.hotspotExpansionError).toBe("热点拓展过于频繁，请 43 秒后重试");
      await vi.runOnlyPendingTimersAsync();
      expect(apiMocks.getHotspotExpansionSession).not.toHaveBeenCalled();
    } finally {
      app.unmount();
      vi.useRealTimers();
    }
  });

  it("shows workspace busy message when hotspot expansion quota is occupied", async () => {
    vi.useFakeTimers();
    apiMocks.generateHotspotExpansion.mockResolvedValue({
      sessionId: "session-001",
      generationStatus: "rate_limited",
      status: "rate_limited",
      rateLimited: true,
      cooldownSeconds: 180,
      retryAfterAt: "2026-07-06T11:15:00",
      quotaStatus: "busy",
      context: { rateLimitReason: "workspace_generation_concurrency" },
      items: [],
    });
    const { app, runtime } = mountRuntime();

    try {
      await runtime.generateHotspotExpansion({
        contentForm: "公众号文章",
        item: {
          id: 101,
          title: "OpenAI releases agent workflow",
        },
        targetPlatformKey: "wechat",
      });

      expect(runtime.state.hotspotExpansionError).toBe("当前工作区热点拓展生成任务较多，请 180 秒后重试");
      await vi.runOnlyPendingTimersAsync();
      expect(apiMocks.getHotspotExpansionSession).not.toHaveBeenCalled();
    } finally {
      app.unmount();
      vi.useRealTimers();
    }
  });
});

function mountRuntime(options: Parameters<typeof useIdeasPageRuntime>[0] = {}): MountedRuntime {
  let runtime = {} as ReturnType<typeof useIdeasPageRuntime>;
  const host = document.createElement("div");
  const app = createApp({
    setup() {
      runtime = useIdeasPageRuntime(options);
      return {};
    },
    template: "<div />",
  });
  document.body.appendChild(host);
  app.mount(host);
  return { app, runtime };
}

async function flushRuntimePromises() {
  for (let index = 0; index < 4; index += 1) {
    await nextTick();
    await Promise.resolve();
  }
}

function deferredValue<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason?: unknown) => void;
  const promise = new Promise<T>((promiseResolve, promiseReject) => {
    resolve = promiseResolve;
    reject = promiseReject;
  });
  return { promise, reject, resolve };
}
