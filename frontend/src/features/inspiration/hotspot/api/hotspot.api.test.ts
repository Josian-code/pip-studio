import { beforeEach, describe, expect, it, vi } from "vitest";

import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";

import {
  generateHotspotExpansion,
  fetchHotspotSourceContent,
  getHotspotDetail,
  getHotspotExpansionSession,
  getHotspotFilters,
  getHotspotSourceContentStatus,
  getHotspotSourceDetail,
  getHotspotTrend,
  getHotspots,
  normalizeHotspotArticlePreview,
  normalizeHotspotExpansion,
  normalizeHotspotDetail,
  normalizeHotspotItem,
  normalizeHotspotPagination,
  normalizeHotspotChannelStatus,
  normalizeHotspotTrend,
  previewHotspotArticle,
  refreshHotspotChannel,
  selectHotspotExpansion,
  type HotspotListPayload,
  type HotspotChannelRefreshQuery,
} from "./hotspot.api";

vi.mock("@/shared/api/request", () => ({
  apiGet: vi.fn(),
  apiPostForm: vi.fn(),
  apiPostJson: vi.fn().mockResolvedValue({ ok: true }),
}));

const getMock = vi.mocked(apiGet);
const postFormMock = vi.mocked(apiPostForm);
const postJsonMock = vi.mocked(apiPostJson);

describe("inspiration api", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("uses lower camel case hotspot payload directly", () => {
    const payload: HotspotListPayload = {
      channels: [{ key: "weibo", label: "微博" }],
      hotspotInventory: {
        currentCount: 4,
        filling: true,
        source: "weibo",
        targetCount: 10,
      },
      hotspots: [
        {
          displayTitle: "展示标题",
          fitLabel: "高匹配",
          id: "hotspot-1",
          imageUrl: "https://example.com/image.png",
          source: "微博",
          sourceHost: "weibo.com",
          region: "domestic",
          regionLabel: "国内",
          summary: "摘要",
          tags: ["AI"],
          timeLabel: "刚刚",
          title: "原始标题",
          translatedTitle: "翻译标题",
          url: "https://example.com",
        },
      ],
      pagination: {
        hasMore: true,
        limit: 10,
        nextOffset: 20,
        offset: 10,
        total: 30,
      },
    };

    expect(payload).toMatchObject({
      channels: [{ key: "weibo", label: "微博" }],
      hotspotInventory: {
        currentCount: 4,
        filling: true,
        source: "weibo",
        targetCount: 10,
      },
      hotspots: [
        {
          displayTitle: "展示标题",
          fitLabel: "高匹配",
          id: "hotspot-1",
          imageUrl: "https://example.com/image.png",
          source: "微博",
          sourceHost: "weibo.com",
          region: "domestic",
          regionLabel: "国内",
          summary: "摘要",
          tags: ["AI"],
          timeLabel: "刚刚",
          title: "原始标题",
          translatedTitle: "翻译标题",
          url: "https://example.com",
        },
      ],
      pagination: {
        hasMore: true,
        limit: 10,
        nextOffset: 20,
        offset: 10,
        total: 30,
      },
    });
  });

  it("loads hotspot channels and industries from the unified filter endpoint", async () => {
    getMock.mockResolvedValue({
      channels: [{ key: "weibo-hot", label: "微博热搜" }],
      industries: [{ key: "ai", label: "AI" }],
    });

    await expect(getHotspotFilters()).resolves.toEqual({
      channels: [{ key: "weibo-hot", label: "微博热搜" }],
      industries: [{ key: "ai", label: "AI" }],
    });
    expect(getMock).toHaveBeenCalledWith("/inspiration/hotspot/filter");
  });

  it("normalizes lower camel case hotspot fields", () => {
    expect(
      normalizeHotspotItem({
        contentType: "video",
        heatScore: 88.6,
        displayTitle: "展示标题",
        firstSeenAt: "2026-07-01T08:00:00",
        fitLabel: "高匹配",
        heatRankNo: 17,
        industries: [{ key: "ai", label: "人工智能", confidence: 0.92 }],
        imageUrl: "https://example.com/new.png",
        lastSeenAt: "2026-07-01T08:15:00",
        rankNo: 3,
        rawHeatText: "128 points",
        rawHeatValue: 128,
        heatConfidence: 0.8,
        heatReason: "source item raw heat",
        heatDelta1h: 12.5,
        heatDelta6h: 40,
        heatDelta24h: 88,
        heatDelta7d: 160,
        rankDelta1h: 4,
        rankDelta6h: 9,
        rankDelta24h: 16,
        rankDelta7d: 28,
        channelCoverageCount: 3,
        title: "原始标题",
      })
    ).toMatchObject({
      contentType: "video",
      heatScore: 88.6,
      displayTitle: "展示标题",
      firstSeenAt: "2026-07-01T08:00:00",
      fitLabel: "高匹配",
      heatRankNo: 17,
      industries: [{ key: "ai", label: "人工智能", confidence: 0.92 }],
      imageUrl: "https://example.com/new.png",
      lastSeenAt: "2026-07-01T08:15:00",
      rankNo: 3,
      rawHeatText: "128 points",
      rawHeatValue: 128,
      heatConfidence: 0.8,
      heatReason: "source item raw heat",
      heatDelta1h: 12.5,
      heatDelta6h: 40,
      heatDelta24h: 88,
      heatDelta7d: 160,
      rankDelta1h: 4,
      rankDelta6h: 9,
      rankDelta24h: 16,
      rankDelta7d: 28,
      channelCoverageCount: 3,
    });

    expect(
      normalizeHotspotPagination(
        {
          hasMore: false,
          limit: 10,
          nextOffset: 20,
          offset: 10,
          total: 99,
        },
        10
      )
    ).toMatchObject({
      hasMore: false,
      nextOffset: 20,
    });
  });

  it("preserves hotspot v2 evidence fields for frontend display", () => {
    const result = normalizeHotspotItem({
      id: 101,
      title: "OpenAI releases agent workflow",
      platformChannels: [
        {
          platformKey: "hacker-news",
          platformName: "Hacker News",
          channelKey: "hacker-news-top",
          channelName: "Top",
          rankNo: 3,
          rawHeatText: "128 points",
          metricType: "points",
          metricJson: "{\"points\":128,\"views\":2048}",
          coverUrl: "https://img.example.com/hn.png",
        },
      ],
      heatEvidence: {
        rankNo: 3,
        rawHeatText: "128 points",
        rawHeatValue: 128,
        metricType: "points",
        metricJson: "{\"points\":128,\"views\":2048}",
        metricUnit: "count",
        sourceWeight: 1.25,
        heatConfidence: 0.88,
        heatReason: "realMetric rawHeat=128",
        heatVersion: "heat-v2",
      },
      timeEvidence: {
        displayTime: "2026-07-01T08:00:00",
        displaySource: "publishedAt",
        publishedAt: "2026-07-01T08:00:00",
        publishedAtRawText: "2 hours ago",
        publishedAtPrecision: "relative",
        publishedAtConfidence: 0.88,
        observedAt: "2026-07-01T10:00:00",
        capturedAt: "2026-07-01T10:01:00",
      },
      coverEvidence: {
        coverUrl: "https://img.example.com/hn.png",
        coverSource: "platform_cover",
        coverConfidence: 0.95,
      },
      fieldCoverage: {
        totalItems: 30,
        titleCoverage: 100,
        urlCoverage: 100,
        coverCoverage: 80,
        publishedAtCoverage: 70,
        metricCoverage: 90,
      },
      cacheStatus: "fallback",
      partial: false,
    });

    expect(result["platformChannels"]).toMatchObject([
      {
        platformName: "Hacker News",
        channelName: "Top",
        rawHeatText: "128 points",
        metricType: "points",
        metricJson: "{\"points\":128,\"views\":2048}",
      },
    ]);
    expect(result["heatEvidence"]).toMatchObject({
      metricType: "points",
      metricJson: "{\"points\":128,\"views\":2048}",
      sourceWeight: 1.25,
      heatVersion: "heat-v2",
    });
    expect(result["timeEvidence"]).toMatchObject({
      displayTime: "2026-07-01T08:00:00",
      displaySource: "publishedAt",
      publishedAtPrecision: "relative",
    });
    expect(result["coverEvidence"]).toMatchObject({
      coverSource: "platform_cover",
      coverConfidence: 0.95,
    });
    expect(result["fieldCoverage"]).toMatchObject({
      coverCoverage: 80,
      metricCoverage: 90,
    });
    expect(result["cacheStatus"]).toBe("fallback");
    expect(result["partial"]).toBe(false);
  });

  it("normalizes hotspot detail payloads", () => {
    const detail = normalizeHotspotDetail({
      item: {
        id: 101,
        channelKey: "hacker-news",
        title: "OpenAI releases agent workflow",
      },
      industries: [
        {
          key: "ai",
          label: "AI",
          confidence: 0.93,
          evidence: "模型发布",
        },
      ],
      channelOccurrences: [
        {
          channelKey: "hacker-news",
          channelName: "Hacker News",
          contentStatus: "empty",
          latestRank: 1,
          latestRawHotText: "128 points",
          heatScore: 0.88,
        },
      ],
      trendSnapshots: [
        {
          capturedAt: "2026-07-01T08:15:00",
          rank: 1,
          heatScore: 0.9,
          trendStatus: "rising",
        },
      ],
    });

    expect(detail).toMatchObject({
      item: {
        id: 101,
        channelKey: "hacker-news",
      },
      industries: [
        {
          key: "ai",
          label: "AI",
          confidence: 0.93,
          evidence: "模型发布",
        },
      ],
      channelOccurrences: [
        {
          channelKey: "hacker-news",
          channelName: "Hacker News",
          contentStatus: "unavailable",
          latestRank: 1,
          latestRawHotText: "128 points",
        },
      ],
    });
    expect(detail).not.toHaveProperty("trendSnapshots");
    expect(detail).not.toHaveProperty("topic");
    expect(detail).not.toHaveProperty("enrichments");
  });

  it("normalizes channel status payloads", () => {
    expect(
      normalizeHotspotChannelStatus({
        channelId: 11,
        platformName: "BBC",
        channelKey: "bbc-world",
        channelName: "BBC World",
        defaultIndustry: "international",
        collectMode: "rss",
        language: "en-US",
        contentType: "news",
        channelProjectRefs: ["RSSHub", "rss-bridge"],
        status: "degraded",
        healthStatus: "degraded",
        collectable: true,
        collectBlockReason: "",
        consecutiveFailureCount: 3,
        lastRunStatus: "failed",
        lastFetchedCount: 12,
        lastErrorMessage: "upstream timeout",
      })
    ).toMatchObject({
      channelId: 11,
      platformName: "BBC",
      channelKey: "bbc-world",
      channelName: "BBC World",
      defaultIndustry: "international",
      collectMode: "rss",
      language: "en-US",
      contentType: "news",
      channelProjectRefs: ["RSSHub", "rss-bridge"],
      status: "degraded",
      healthStatus: "degraded",
      collectable: true,
      collectBlockReason: "",
      consecutiveFailureCount: 3,
      lastRunStatus: "failed",
      lastFetchedCount: 12,
      lastErrorMessage: "upstream timeout",
    });
  });

  it("normalizes hotspot expansion payloads with create references", () => {
    expect(
      normalizeHotspotExpansion({
        sessionId: "session-001",
        expiresAt: "2026-07-06T16:00",
        cacheStatus: "session",
        generationStatus: "completed",
        status: "completed",
        commandId: 601,
        jobId: 701,
        rateLimited: false,
        cooldownSeconds: 0,
        retryAfterAt: "",
        quotaStatus: "ok",
        context: {
          persona: { platform: "wechat" },
        },
        items: [
          {
            id: 801,
            sessionItemId: 1,
            topicTitle: "AI Agent 会改写内容团队分工吗",
            angleType: "行业解读",
            recommendedPlatformKey: "wechat",
            contentForm: "公众号文章",
            targetAudience: "内容团队负责人",
            coreViewpoint: "Agent 会先改变内容生产协作方式。",
            outline: ["现象", "", "影响"],
              reference: { links: ["https://example.com/a"] },
            riskTips: ["避免夸大"],
            createPayload: {
              sourceType: "hotspot_expansion",
              hotspotItemId: 101,
              title: "AI Agent 会改写内容团队分工吗",
              contentForm: "公众号文章",
              outline: ["现象", "影响"],
              coreViewpoint: "Agent 会先改变内容生产协作方式。",
              referenceLinks: ["https://example.com/a"],
              riskTips: ["避免夸大"],
              targetAccountId: 9001,
              targetPlatformKey: "wechat",
            },
            sortWeight: 100,
            selected: false,
          },
        ],
      })
    ).toMatchObject({
      sessionId: "session-001",
      expiresAt: "2026-07-06T16:00",
      cacheStatus: "session",
      generationStatus: "completed",
      status: "completed",
      commandId: 601,
      jobId: 701,
      rateLimited: false,
      cooldownSeconds: 0,
      retryAfterAt: "",
      quotaStatus: "ok",
      items: [
        {
          id: 801,
          sessionItemId: 1,
          topicTitle: "AI Agent 会改写内容团队分工吗",
          outline: ["现象", "影响"],
          riskTips: ["避免夸大"],
          createPayload: {
            sourceType: "hotspot_expansion",
            hotspotItemId: 101,
            referenceLinks: ["https://example.com/a"],
          },
        },
      ],
    });
  });

  it("normalizes article preview payloads without full article content", () => {
    const preview = normalizeHotspotArticlePreview({
      itemId: 101,
      hotspotKey: "hotspot:v1:openai-agent",
      channelKey: "hacker-news",
      platformKey: "hacker-news",
      url: "https://example.com/a",
      finalUrl: "https://example.com/a?ref=hn",
      canonicalUrl: "https://example.com/a",
      title: "OpenAI releases agent workflow",
      author: "Jane",
      publishedAt: "2026-07-06T08:00:00",
      fetchedAt: "2026-07-06T08:03:00",
      contentHash: "hash-1",
      summary: "摘要",
      excerpts: ["片段 A", "片段 B"],
      riskTips: ["核对原文事实"],
      extractStatus: "success",
      extractConfidence: 0.91,
      cacheStatus: "miss",
      cacheKey: "hotspot:article:public:abc",
      rateLimited: false,
      cooldownSeconds: 0,
      retryAfterAt: "",
      content: "完整正文不进入前端契约",
    });

    expect(preview).toMatchObject({
      itemId: 101,
      hotspotKey: "hotspot:v1:openai-agent",
      channelKey: "hacker-news",
      title: "OpenAI releases agent workflow",
      summary: "摘要",
      excerpts: ["片段 A", "片段 B"],
      riskTips: ["核对原文事实"],
      extractStatus: "success",
      extractConfidence: 0.91,
      cacheStatus: "miss",
    });
    expect(preview).not.toHaveProperty("content");
    expect(preview).not.toHaveProperty("snapshotId");
    expect(preview).not.toHaveProperty("saved");
  });

  it("queries hotspot list with source key filter", async () => {
    await getHotspots({ channelKey: "bbc-sport", limit: 20 });

    expect(getMock).toHaveBeenCalledWith("/inspiration/hotspot/list", {
      query: { channelKey: "bbc-sport", limit: 20 },
    });
  });

  it("passes business identity fields to detail and trend APIs", async () => {
    await getHotspotDetail({
      hotspotKey: "hotspot:v1:openai-agent",
      channelKey: "hacker-news",
      url: "https://example.com/openai-agent",
    });
    await getHotspotTrend({
      hotspotKey: "hotspot:v1:openai-agent",
      channelKey: "hacker-news",
      timeRange: "6h",
      url: "https://example.com/openai-agent",
    });

    expect(getMock).toHaveBeenCalledWith("/inspiration/hotspot/detail", {
      query: {
        hotspotKey: "hotspot:v1:openai-agent",
        channelKey: "hacker-news",
        url: "https://example.com/openai-agent",
      },
    });
    expect(getMock).toHaveBeenCalledWith("/inspiration/hotspot/trend", {
      query: {
        hotspotKey: "hotspot:v1:openai-agent",
        channelKey: "hacker-news",
        timeRange: "6h",
        url: "https://example.com/openai-agent",
      },
    });
  });

  it("normalizes the channel item identity returned by hotspot lists", () => {
    expect(normalizeHotspotItem({
      id: 101,
      channelItemId: 201,
    })).toEqual(expect.objectContaining({
      id: 101,
      channelItemId: 201,
    }));
  });

  it("queries and normalizes independent hotspot trend payloads", async () => {
    getMock.mockResolvedValueOnce({
      hotspotKey: "hotspot:v1:openai-agent",
      timeRange: "24h",
      empty: false,
      rankScope: "channel",
      trendStatus: "burst",
      points: [
        {
          capturedAt: "2026-07-05T08:00:00",
          heatScore: 0.72,
          heatRankNo: 8,
          rawHeatValue: 1200,
          channelCoverageCount: 2,
          trendStatus: "rising",
          surge: false,
          surgeReason: "",
        },
        {
          capturedAt: "2026-07-05T09:00:00",
          heatScore: 0.94,
          heatRankNo: 2,
          rawHeatValue: 3200,
          channelCoverageCount: 4,
          trendStatus: "burst",
          surge: true,
          surgeReason: "1h heat delta exceeded threshold",
        },
      ],
      latestPoint: {
        capturedAt: "2026-07-05T09:00:00",
        heatScore: 0.94,
        heatRankNo: 2,
        trendStatus: "burst",
      },
      fetchedAt: "2026-07-05T09:01:00",
    });

    const trend = await getHotspotTrend({ itemId: 101, timeRange: "24h" });

    expect(getMock).toHaveBeenCalledWith("/inspiration/hotspot/trend", {
      query: { itemId: 101, timeRange: "24h" },
    });
    expect(normalizeHotspotTrend(trend)).toMatchObject({
      hotspotKey: "hotspot:v1:openai-agent",
      timeRange: "24h",
      empty: false,
      rankScope: "channel",
      trendStatus: "burst",
      points: [
        {
          capturedAt: "2026-07-05T08:00:00",
          heatScore: 0.72,
          heatRankNo: 8,
          trendStatus: "rising",
          surge: false,
        },
        {
          capturedAt: "2026-07-05T09:00:00",
          heatScore: 0.94,
          heatRankNo: 2,
          trendStatus: "burst",
          surge: true,
        },
      ],
      latestPoint: {
        capturedAt: "2026-07-05T09:00:00",
        heatScore: 0.94,
        heatRankNo: 2,
      },
    });
  });

  it("normalizes hotspot expansion status from the standard status field", () => {
    expect(
      normalizeHotspotExpansion({
        sessionId: "session-002",
        status: "queued",
        jobId: 702,
        items: [],
      })
    ).toMatchObject({
      sessionId: "session-002",
      generationStatus: "queued",
      status: "queued",
      jobId: 702,
      items: [],
    });
  });

  it("submits single channel refresh hint with channel key query", async () => {
    const query: HotspotChannelRefreshQuery = { channelKey: "producthunt-today" };

    await refreshHotspotChannel(query);

    expect(postJsonMock).toHaveBeenCalledWith("/inspiration/hotspot/channel/refresh", {}, { query });
  });

  it("queries and submits hotspot expansion APIs", async () => {
    await getHotspotExpansionSession({ sessionId: "session-001" });
    await generateHotspotExpansion({
      angleCount: 6,
      contentForm: "公众号文章",
      force: true,
      itemId: 101,
      targetPlatformKey: "wechat",
    });
    await generateHotspotExpansion({
      contentForm: "公众号文章",
      hotspotKey: "hotspot:v1:openai-agent",
      channelKey: "hacker-news",
      targetPlatformKey: "wechat",
      url: "https://example.com/openai-agent",
    });
    await selectHotspotExpansion({ sessionId: "session-001", sessionItemId: 1 });

    expect(getMock).toHaveBeenCalledWith("/inspiration/hotspot/expansion/session", {
      query: { sessionId: "session-001" },
    });
    expect(postJsonMock).toHaveBeenCalledWith("/inspiration/hotspot/expansion/generate", {
      angleCount: 6,
      contentForm: "公众号文章",
      force: true,
      itemId: 101,
      targetPlatformKey: "wechat",
    });
    expect(postJsonMock).toHaveBeenCalledWith("/inspiration/hotspot/expansion/generate", {
      contentForm: "公众号文章",
      hotspotKey: "hotspot:v1:openai-agent",
      channelKey: "hacker-news",
      targetPlatformKey: "wechat",
      url: "https://example.com/openai-agent",
    });
    expect(postJsonMock).toHaveBeenCalledWith("/inspiration/hotspot/expansion/select", {
      sessionId: "session-001",
      sessionItemId: 1,
    });
  });

  it("posts article preview through the short-cache endpoint", async () => {
    await previewHotspotArticle({ itemId: 101, workspaceScoped: false });
    await previewHotspotArticle({
      hotspotKey: "hotspot:v1:openai-agent",
      channelKey: "hacker-news",
      url: "https://example.com/openai-agent",
      workspaceScoped: false,
    });

    expect(postJsonMock).toHaveBeenCalledWith("/inspiration/hotspot/article/preview", {
      itemId: 101,
      workspaceScoped: false,
    });
    expect(postJsonMock).toHaveBeenCalledWith("/inspiration/hotspot/article/preview", {
      hotspotKey: "hotspot:v1:openai-agent",
      channelKey: "hacker-news",
      url: "https://example.com/openai-agent",
      workspaceScoped: false,
    });
  });

  it("uses hotspot-scoped source detail and content endpoints", async () => {
    const query = { hotspotItemId: 101, channelItemId: 501 };
    getMock.mockResolvedValue({ contentStatus: "empty" });
    postFormMock.mockResolvedValue({
      contentStatus: "fetching",
      existingContent: false,
      itemId: 501,
      retryAfterSeconds: 2,
      reusedJob: false,
    });

    await getHotspotSourceDetail(query);
    await fetchHotspotSourceContent(query);
    await getHotspotSourceContentStatus(query);

    expect(getMock).toHaveBeenCalledWith("/inspiration/hotspot/source/detail", { query });
    expect(getMock).toHaveBeenCalledWith("/inspiration/hotspot/source/content/status", { query });
    expect(postFormMock).toHaveBeenCalledWith(
      "/inspiration/hotspot/source/content/fetch",
      expect.any(FormData)
    );
    const form = postFormMock.mock.calls[0]?.[1] as FormData;
    expect(form.get("hotspotItemId")).toBe("101");
    expect(form.get("channelItemId")).toBe("501");
  });
});
