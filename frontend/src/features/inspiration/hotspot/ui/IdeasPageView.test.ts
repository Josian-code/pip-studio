import { createApp, h, nextTick, type App } from "vue";
import { createMemoryHistory, createRouter } from "vue-router";
import { afterEach, describe, expect, it } from "vitest";

import type { InspirationIdea } from "@/entities/inspiration";
import type { HotspotItem } from "../api";
import type { IdeasState } from "../model/types";
import IdeasPageView from "./IdeasPageView.vue";
import type { HotspotAdoptionAction } from "./IdeasPageView.vue";

interface MountedView {
  app: App;
  host: HTMLDivElement;
}

describe("IdeasPageView hotspot detail actions", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("opens hotspot detail by clicking the whole news row", () => {
    const opened: InspirationIdea[] = [];
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      tags: ["AI"],
    };
    const { host } = mountView(idea, (item) => opened.push(item));

    const newsRow = host.querySelector<HTMLElement>(".ideas-news-row");
    newsRow?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

    expect(newsRow?.getAttribute("role")).toBe("button");
    expect(newsRow?.getAttribute("tabindex")).toBe("0");
    expect(opened).toHaveLength(1);
    expect(opened[0]?.id).toBe(101);
  });

  it("keeps the clicked platform identity visible while hotspot detail is loading", async () => {
    const idea: InspirationIdea = {
      id: 101,
      title: "平台热点",
      platformName: "微博",
      channelName: "实时热搜",
      platformLogoUrl: "/assets/images/platform-logos/weibo.png",
    };
    const { host } = mountView(idea, () => {}, {
      hotspotDetailOpen: true,
      hotspotDetailLoading: true,
      hotspotDetail: null,
    }, () => {}, () => {}, () => {}, {
      activeChannel: "channel:11",
      activePlatform: "platform:1",
      sourceLabel: () => "微博",
    });

    host.querySelector<HTMLElement>(".ideas-news-row")?.click();
    await nextTick();

    const header = document.body.querySelector(".ideas-detail-header-context");
    expect(header?.textContent).toBe("热点榜");
    expect(header?.querySelector(".platform-avatar")).toBeNull();
  });

  it("shows only real hotspot industries and never falls back to channel tags", () => {
    const { host } = mountView({
      id: 101,
      title: "热点标题",
      platformName: "微博",
      channelName: "热搜榜",
      tags: ["热榜"],
      industries: [],
    }, () => {});

    const industryValue = host.querySelector(".ideas-card-facts .is-industry dd");
    expect(industryValue?.textContent?.trim()).toBe("未分类");
  });

  it("keeps platform favorites and list refresh independent in the results toolbar", () => {
    const events: string[] = [];
    const { host } = mountView(
      { id: 101, title: "热点标题" },
      () => {},
      {},
      undefined,
      () => events.push("refresh"),
      undefined,
      {
        activePlatform: "platform:1",
        platformFollowAvailable: true,
        platformFollowLabel: "微博",
        "onToggle-platform-follow": () => events.push("follow"),
      }
    );
    const buttons = host.querySelectorAll<HTMLButtonElement>(".ideas-result-head button");
    expect(Array.from(buttons, (button) => button.textContent?.trim())).toEqual(["收藏微博", "刷新列表"]);
    buttons[0]!.click();
    expect(events).toEqual(["follow"]);
    buttons[1]!.click();
    expect(events).toEqual(["follow", "refresh"]);
  });

  it("does not render hotspot cache notices or the topic ranking block on the ordinary page", () => {
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      tags: ["AI"],
    };

    mountView(idea, () => {}, {
      hotspotCacheStatus: "empty",
      hotspotRefreshRecommended: true,
    });

    expect(document.body.textContent).not.toContain("建议刷新热点来源");
    expect(document.body.textContent).not.toContain("缓存状态 empty");
    expect(document.body.textContent).not.toContain("话题榜");
    expect(document.body.textContent).not.toContain("8 个话题");
  });

  it("does not invent static news platforms when the backend returns none", () => {
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      tags: ["AI"],
    };

    mountView(idea, () => {}, {}, () => {}, () => {}, () => {}, {
      channelOptions: [],
      industryOptions: [],
      platformOptions: [],
    });

    expect(document.body.textContent).toContain("平台");
    expect(document.body.textContent).toContain("行业");
    expect(document.body.textContent).toContain("全部");
    expect(document.body.textContent).not.toContain("今日头条");
    expect(document.body.textContent).not.toContain("搜狐网");
    expect(document.body.textContent).not.toContain("网易号");
  });

  it("renders backend hotspot source filters instead of static platform guesses", () => {
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      tags: ["AI"],
    };

    mountView(idea, () => {}, {}, () => {}, () => {}, () => {}, {
      channelOptions: [],
      platformOptions: [
        { key: "all", label: "全部" },
        {
          key: "platform:1",
          label: "Hacker News",
          platformLogoUrl: "assets/images/platform-logos/hacker-news.png",
        },
        {
          key: "platform:2",
          label: "GitHub",
          platformLogoUrl: "assets/images/model-provider-logos/GitHub.svg",
        },
      ],
      industryOptions: [
        { key: "all", label: "全部" },
        { key: "ai", label: "AI" },
      ],
    });

    expect(document.body.textContent).toContain("Hacker News");
    expect(document.body.textContent).toContain("GitHub");
    expect(document.body.textContent).toContain("AI");
    expect(
      document.body.querySelector<HTMLImageElement>(".ideas-filter-chips .platform-avatar img")
        ?.getAttribute("src")
    ).toBe("/assets/images/platform-logos/hacker-news.png");
    expect(document.body.textContent).not.toContain("今日头条");
    expect(document.body.textContent).not.toContain("搜狐网");
  });

  it("renders backend hotspot platforms as one flat filter list", () => {
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      tags: ["AI"],
    };

    mountView(idea, () => {}, {}, () => {}, () => {}, () => {}, {
      activeChannel: "channel:11",
      activePlatform: "platform:1",
      channelOptions: [
        { key: "channel:11", label: "实时热搜", platformId: 1 },
      ],
      platformOptions: [
        { key: "all", label: "全部平台", region: "all" },
        { key: "platform:1", label: "微博", region: "domestic" },
        { key: "platform:2", label: "Hacker News", region: "international" },
        { key: "platform:3", label: "GitHub", region: "global" },
      ],
      industryOptions: [{ key: "all", label: "全部" }],
    });

    const platformRow = Array.from(
      document.body.querySelectorAll<HTMLElement>(".ideas-filter-row")
    ).find((row) => row.querySelector(".ideas-filter-label")?.textContent === "平台");
    const platformLabels = Array.from(
      platformRow?.querySelectorAll<HTMLButtonElement>(".ideas-filter-chips button") || []
    ).map((button) => button.querySelector(":scope > span:last-child")?.textContent?.trim() || "");
    const channelRow = Array.from(
      document.body.querySelectorAll<HTMLElement>(".ideas-filter-row")
    ).find((row) => row.querySelector(".ideas-filter-label")?.textContent === "热榜");
    const channelLabels = Array.from(
      channelRow?.querySelectorAll<HTMLButtonElement>(".ideas-filter-chips button") || []
    ).map((button) => button.textContent?.trim());
    const filterPanel = document.body.querySelector<HTMLElement>(".ideas-filter-panel");
    const filterLabels = Array.from(
      filterPanel?.querySelectorAll<HTMLElement>(".ideas-filter-label") || []
    ).map((label) => label.textContent?.trim());

    expect(platformLabels).toEqual(["全部平台", "微博", "Hacker News", "GitHub"]);
    expect(channelLabels).toEqual(["实时热搜"]);
    expect(filterLabels).not.toContain("排序");
    expect(filterPanel?.textContent).not.toContain("热度分");
    expect(document.body.textContent).not.toContain("国内平台");
    expect(document.body.textContent).not.toContain("国外平台");
    expect(document.body.textContent).not.toContain(
      "热度与变化会随可采集字段变化，列表中会标记当前使用的数据来源。"
    );
    expect(document.body.textContent).toContain("实时热搜");
  });

  it("submits publication dates and keyword only after clicking search", async () => {
    const submissions: Array<{ end: string; keyword: string; start: string }> = [];
    const { host } = mountView(
      { id: 101, title: "热点标题" },
      () => {},
      {},
      () => {},
      () => {},
      () => {},
      {
        publishedEnd: "2026-07-21T08:00:00",
        publishedStart: "2026-07-20T08:00:00",
        "onSubmit-search": (payload: { end: string; keyword: string; start: string }) => submissions.push(payload),
      }
    );

    const timeRow = Array.from(host.querySelectorAll<HTMLElement>(".ideas-filter-row")).find(
      (row) => row.querySelector(".ideas-filter-label")?.textContent === "发布时间"
    );
    timeRow?.querySelector<HTMLButtonElement>("button")?.click();
    const input = host.querySelector<HTMLInputElement>(".ideas-search-input input");
    expect(input?.placeholder).toBe("搜索热点标题或概述");
    if (input) {
      input.value = "人工智能";
      input.dispatchEvent(new Event("input", { bubbles: true }));
    }
    await nextTick();

    expect(submissions).toHaveLength(0);

    Array.from(host.querySelectorAll<HTMLButtonElement>("button"))
      .find((button) => button.textContent?.trim() === "搜索")
      ?.click();

    expect(submissions).toEqual([{ end: "", keyword: "人工智能", start: "" }]);
  });

  it("switches detail header, title and cover platform to the selected source", async () => {
    const idea: InspirationIdea = {
      id: 102,
      title: "神舟二十四号发射成功",
      summary: "多平台同时报道。",
      source: "微博",
      channelCoverageCount: 2,
      heatRankNo: 1,
    };
    mountView(idea, () => {}, {
      hotspotDetailOpen: true,
      hotspotDetail: {
        item: {
          id: 102,
          title: "神舟二十四号发射成功",
          platformName: "微博",
          channelName: "实时热搜",
        },
        industries: [],
        channelOccurrences: [
          { id: 601, channelName: "实时热搜", platformKey: "weibo", platformName: "微博", title: "神舟二十四号发射成功", latestRank: 1, latestRawHotText: " Unavailable " },
          { id: 602, channelName: "热榜", platformKey: "douyin", platformName: "抖音", title: "神24发射圆满成功", latestRank: 3, latestRawHotText: "unavaliable" },
        ],
      },
      hotspotSourceItemId: 602,
    });

    await nextTick();

    const header = document.body.querySelector(".ideas-detail-header-context")?.textContent || "";
    expect(header).toBe("热点榜");
    expect(document.body.querySelector(".ideas-detail-heading h3")?.textContent).toBe("神24发射圆满成功");
    expect(Array.from(document.body.querySelectorAll(".ideas-source-tab-meta > span:nth-child(2) strong"), el => el.textContent))
      .toEqual(["暂无", "暂无"]);
    expect(document.body.textContent).toContain("2 个来源 · 2 个平台共振");
    expect(document.body.querySelector(".ideas-news-rank-number")?.textContent).toBe("1");
    expect(document.body.querySelector(".ideas-news-rank-tile")?.textContent).not.toContain("共振");
    const detailTile = document.body.querySelector(".ideas-detail-rank-tile");
    expect(detailTile).toBeTruthy();
    expect(detailTile?.textContent).not.toContain("共振");
  });

  it("renders backend hotspot detail facts in the detail modal", async () => {
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      tags: ["AI"],
    };
    mountView(idea, () => {}, {
      hotspotDetailOpen: true,
      hotspotDetail: {
        item: {
          id: 101,
          title: "OpenAI releases agent workflow",
          summary: "Agent workflow coverage across platforms.",
          platformName: "Hacker News",
          channelName: "Top",
          url: "https://news.ycombinator.com/item?id=101",
        },
        industries: [{ key: "ai", label: "AI", confidence: 0.94, evidence: "模型发布" }],
        channelOccurrences: [
          {
            id: 501,
            channelKey: "hacker-news",
            channelName: "Hacker News",
            platformName: "Hacker News",
            contentAvailable: true,
            latestRank: 1,
            heatScore: 0.88,
            lastSeenAt: "2026-07-01T08:16:00",
            channelUrl: "https://news.ycombinator.com/item?id=101",
          },
        ],
      },
      hotspotSourceItemId: 501,
      hotspotSourceDetail: {
        itemId: 501,
        channelId: 11,
        channelKey: "hacker-news",
        channelName: "Hacker News",
        inspirationType: "article",
        platformName: "Hacker News",
        title: "OpenAI releases agent workflow",
        summary: "Agent workflow coverage across platforms.",
        contentFormat: "html",
        contentBody: "<p>完整来源正文</p>",
        contentSizeBytes: 20,
        contentStatus: "ready",
        coverSourceUrl: "https://img.example.com/cover.jpg",
        media: [{
          mediaKey: "cover",
          playbackAvailable: false,
          playbackMode: "external",
          sourceUrl: "https://img.example.com/cover.jpg",
          type: "image",
        }],
        rawHeatText: "128 points",
        publishedTime: "2026-07-01T08:00:00",
      },
      hotspotTrend: {
        cacheStatus: "fresh",
        empty: false,
        hotspotKey: "hotspot:101",
        rankScope: "global",
        latestPoint: {
          capturedAt: "2026-07-01T08:15:00",
          heatRankNo: 1,
          heatScore: 0.9,
          rankDelta: -3,
          trendStatus: "rising",
        },
        points: [
          {
            capturedAt: "2026-07-01T06:15:00",
            heatRankNo: 5,
            heatScore: 0.42,
            rankDelta: 0,
            trendStatus: "stable",
          },
          {
            capturedAt: "2026-07-01T07:15:00",
            heatRankNo: 3,
            heatScore: 0.68,
            rankDelta: 2,
            trendStatus: "rising",
          },
          {
            capturedAt: "2026-07-01T08:15:00",
            heatRankNo: 1,
            heatScore: 0.9,
            rankDelta: -3,
            trendStatus: "rising",
          },
        ],
        timeRange: "24h",
        trendStatus: "rising",
      },
    });

    await nextTick();

    expect(document.body.textContent).toContain("OpenAI releases agent workflow");
    expect(document.body.textContent).toContain("AI");
    expect(document.body.textContent).toContain("Hacker News");
    expect(document.body.textContent).toContain("0.9");
    expect(document.body.textContent).toContain("趋势记录");
    expect(document.body.textContent).toContain("话题拓展");
    expect(document.body.textContent).toContain("1 个来源");
    expect(document.body.textContent).toContain("原文");
    expect(document.body.querySelector(".ideas-source-heading .app-tooltip")).toBeTruthy();
    expect(document.body.textContent).toContain("完整来源正文");
    expect(document.body.textContent).toContain("可阅读");
    expect(document.body.querySelector(".ideas-source-content h4")).toBeNull();
    expect(document.body.querySelector(".ideas-source-content img")).toBeNull();
    expect(document.body.textContent).not.toContain("渠道记录");
    expect(document.body.querySelector(".ideas-detail-header-context")?.textContent).toBe("热点榜");
    expect(document.body.querySelector(".ideas-detail-header-actions")).toBeNull();
    expect(document.body.querySelectorAll(".ideas-source-tab")).toHaveLength(1);
    expect(document.body.querySelector(".ideas-source-tab")?.textContent).toContain("可阅读");
    expect(document.body.querySelector(".ideas-source-tab-meta")?.textContent).toContain("来源排名#1");
    const rows = document.body.querySelectorAll(".ideas-source-tab-meta > span");
    expect(Array.from(rows, row => row.querySelector("small")?.textContent))
      .toEqual(["来源排名", "原始热度", "发布时间"]);
    expect(rows[1]?.querySelector("strong")?.textContent).toBe("128 points");
    expect(document.body.querySelector(".ideas-detail-signal")?.textContent).not.toContain("原始热度");
    expect(document.body.querySelectorAll(".ideas-detail-signal > div")).toHaveLength(3);
    expect(document.body.querySelector(".ideas-source-toolbar")).toBeNull();
    expect(document.body.querySelector(".ideas-source-meta")).toBeNull();
    expect(document.body.querySelector(".ideas-source-identity")).toBeNull();
    expect(document.body.textContent).toContain("打开平台原文");
    expect(document.body.querySelector(".ideas-source-tabs")).toBeTruthy();
    expect(document.body.querySelector(".ideas-source-original-section")).toBeTruthy();
    expect(document.body.querySelector(".ideas-source-reader-identity")).toBeNull();
    expect(document.body.querySelector(".ideas-source-section .studio-workspace-tabs")).toBeNull();
    expect(document.body.querySelector(".ideas-trend-line")).toBeTruthy();
    expect(document.body.querySelectorAll(".ideas-trend-point")).toHaveLength(0);
    expect(document.body.querySelectorAll(".ideas-trend-point-halo")).toHaveLength(0);
    expect(document.body.querySelector(".ideas-trend-area")).toBeNull();

    const hoverAreas = document.body.querySelectorAll<SVGRectElement>(".ideas-trend-hit-area");
    expect(hoverAreas).toHaveLength(3);
    hoverAreas[0]?.dispatchEvent(new MouseEvent("mouseenter"));
    await nextTick();

    expect(document.body.querySelector(".ideas-trend-hover-card")?.textContent).toContain("热度分 0.42");
    expect(document.body.querySelector(".ideas-trend-hover-card")?.textContent).toContain("全网排名 #5");
    expect(document.body.querySelector(".ideas-trend-tooltip")).toBeNull();
    expect(document.body.querySelector(".ideas-trend-chart title")).toBeNull();
  });

  it("shows only the unavailable message when a hotspot source has no正文", async () => {
    const idea: InspirationIdea = { id: 101, title: "只有封面的热点", source: "平台 A" };
    mountView(idea, () => {}, {
      hotspotDetailOpen: true,
      hotspotDetail: {
        item: { id: 101, title: "只有封面的热点" },
        industries: [],
        channelOccurrences: [
          {
            id: 501,
            channelKey: "channel-a",
            channelName: "热榜 A",
            platformName: "平台 A",
            contentAvailable: false,
            contentStatus: "unavailable",
          },
        ],
      },
      hotspotSourceItemId: 501,
      hotspotSourceDetail: {
        itemId: 501,
        channelId: 11,
        channelKey: "channel-a",
        channelName: "热榜 A",
        inspirationType: "article",
        title: "只有封面的热点",
        summary: "卡片副标题",
        contentFormat: "html",
        contentBody: "<img src='https://img.example.com/cover.jpg'>",
        contentSizeBytes: 48,
        contentStatus: "unavailable",
        coverSourceUrl: "https://img.example.com/cover.jpg",
        media: [{
          mediaKey: "cover",
          playbackAvailable: false,
          playbackMode: "external",
          sourceUrl: "https://img.example.com/cover.jpg",
          type: "image",
        }],
      },
    });

    await nextTick();

    const sourceContent = document.body.querySelector(".ideas-source-content");
    expect(sourceContent?.textContent?.trim()).toBe("无法获取原文，可通过查看原文访问来源页面。");
    expect(sourceContent?.querySelector("img")).toBeNull();
    expect(sourceContent?.textContent).not.toContain("只有封面的热点");
    expect(sourceContent?.textContent).not.toContain("卡片副标题");
    expect(sourceContent?.textContent).not.toContain("重新获取");
  });

  it("allows a long hotspot detail summary to expand and collapse", async () => {
    const longSummary = [
      "这是一段用于验证详情副标题展开能力的较长概述，应该默认收起为两行，并且可以在用户需要时查看完整内容。",
      "这里继续补充热点背景、事件影响和来源说明，确保测试覆盖真实的长副标题场景。",
    ]
      .join("")
      .repeat(2);
    mountView(
      {
        id: 101,
        title: "热点标题",
        summary: longSummary,
        source: "Hacker News",
      },
      () => {},
      {
        hotspotDetailOpen: true,
        hotspotDetail: {
          item: {
            id: 101,
            title: "热点标题",
            summary: longSummary,
            platformName: "Hacker News",
            channelName: "Top",
          },
          industries: [],
          channelOccurrences: [],
        },
      }
    );

    await nextTick();

    const summary = document.body.querySelector<HTMLElement>(".ideas-detail-summary p");
    const toggle = document.body.querySelector<HTMLButtonElement>(".ideas-detail-summary-toggle");
    expect(summary?.classList.contains("is-expanded")).toBe(false);
    expect(toggle?.textContent).toContain("展开");
    expect(toggle?.getAttribute("aria-expanded")).toBe("false");

    toggle?.click();
    await nextTick();

    expect(summary?.classList.contains("is-expanded")).toBe(true);
    expect(toggle?.textContent).toContain("收起");
    expect(toggle?.getAttribute("aria-expanded")).toBe("true");

    toggle?.click();
    await nextTick();

    expect(summary?.classList.contains("is-expanded")).toBe(false);
    expect(toggle?.getAttribute("aria-expanded")).toBe("false");
  });

  it("labels trend hover ranks as platform ranks in a platform hotlist detail", async () => {
    const idea: InspirationIdea = {
      id: 101,
      title: "平台热点",
      source: "Hacker News",
    };
    mountView(idea, () => {}, {
      hotspotDetailOpen: true,
      hotspotDetail: {
        item: {
          id: 101,
          title: "平台热点",
          source: "Hacker News",
        },
        industries: [],
        channelOccurrences: [],
      },
      hotspotTrend: {
        empty: false,
        hotspotKey: "hotspot:101",
        rankScope: "channel",
        latestPoint: {
          capturedAt: "2026-07-01T08:15:00",
          heatRankNo: 2,
          heatScore: 88,
        },
        points: [
          {
            capturedAt: "2026-07-01T08:15:00",
            heatRankNo: 2,
            heatScore: 88,
          },
        ],
        timeRange: "24h",
        trendStatus: "stable",
      },
    });

    await nextTick();
    document.body.querySelector<SVGRectElement>(".ideas-trend-hit-area")
      ?.dispatchEvent(new MouseEvent("mouseenter"));
    await nextTick();

    const hoverCard = document.body.querySelector(".ideas-trend-hover-card")?.textContent || "";
    expect(hoverCard).toContain("平台排名 #2");
    expect(hoverCard).not.toContain("全网排名");
  });

  it("switches the inline original reader from a source card", async () => {
    const selectedSources: Array<string | number> = [];
    const idea: InspirationIdea = { id: 101, title: "跨平台热点", source: "平台 A" };
    mountView(
      idea,
      () => {},
      {
        hotspotDetailOpen: true,
        hotspotDetail: {
          item: { id: 101, title: "跨平台热点" },
          industries: [],
          channelOccurrences: [
            { id: 501, channelKey: "channel-a", channelName: "热榜 A", platformName: "平台 A" },
            { id: 502, channelKey: "channel-b", channelName: "热榜 B", platformName: "平台 B" },
          ],
        },
        hotspotSourceItemId: 501,
        hotspotSourceDetail: {
          itemId: 501,
          channelId: 11,
          channelKey: "channel-a",
          channelName: "热榜 A",
          inspirationType: "article",
          title: "来源标题",
          contentFormat: "text",
          contentBody: "来源正文",
          contentSizeBytes: 12,
          contentStatus: "ready",
          media: [],
        },
      },
      () => {},
      () => {},
      () => {},
      {},
      () => {},
      () => {},
      (channelItemId) => selectedSources.push(channelItemId)
    );

    await nextTick();
    const tabs = document.body.querySelectorAll<HTMLButtonElement>(".ideas-source-tab-select");
    expect(tabs).toHaveLength(2);
    tabs[1]?.click();
    await nextTick();

    expect(selectedSources).toEqual([502]);
    expect(document.body.querySelector(".ideas-source-tabs")).toBeTruthy();
    expect(document.body.querySelector(".ideas-source-original-section")).toBeTruthy();
  });

  it("renders a duplicated detail title and summary only once", async () => {
    const repeatedText = "同一条热点标题";
    const idea: InspirationIdea = {
      id: 101,
      title: repeatedText,
      summary: repeatedText,
      source: "Hacker News",
      tags: ["AI"],
    };
    mountView(idea, () => {}, {
      hotspotDetailOpen: true,
      hotspotDetail: {
        item: {
          id: 101,
          title: repeatedText,
          summary: repeatedText,
          platformName: "Hacker News",
          channelName: "Top",
        },
        industries: [],
        channelOccurrences: [],
      },
    });

    await nextTick();

    const detailText = document.body.querySelector(".ideas-detail-modal-body")?.textContent || "";
    expect(detailText.match(new RegExp(repeatedText, "g"))).toHaveLength(1);
  });

  it("renders hotspot v2 source evidence in the news row and detail modal", async () => {
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      platformLogoUrl: "assets/images/platform-logos/hacker-news.png",
      tags: ["AI"],
      platformChannels: [
        {
          platformName: "Hacker News",
          platformLogoUrl: "assets/images/platform-logos/hacker-news.png",
          channelName: "Top",
          channelKey: "hacker-news-top",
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
        metricUnit: "count",
        metricJson: "{\"points\":128,\"views\":2048}",
        sourceWeight: 1.25,
        heatConfidence: 0.88,
        heatReason: "realMetric rawHeat=128",
      },
      timeEvidence: {
        displayTime: "2026-07-01T08:00:00",
        displaySource: "publishedAt",
        publishedAt: "2026-07-01T08:00:00",
        publishedAtRawText: "2 hours ago",
        publishedAtPrecision: "relative",
        publishedAtConfidence: 0.88,
      },
      coverEvidence: {
        coverUrl: "https://img.example.com/hn.png",
        coverSource: "platform_cover",
        coverConfidence: 0.95,
      },
      heatScore: 92.6,
      firstSeenAt: "2026-06-30T08:00:00Z",
      lastSeenAt: "2026-07-02T09:15:00",
      rankDelta1h: 6,
      trendStatus: "rising",
      fieldCoverage: {
        coverCoverage: 80,
        metricCoverage: 90,
        publishedAtCoverage: 70,
      },
      cacheStatus: "fallback",
      partial: false,
    };
    mountView(idea, () => {}, {
      hotspotDetailOpen: true,
      hotspotDetail: {
        item: idea as HotspotItem,
        industries: [],
        channelOccurrences: [],
      },
    });

    await nextTick();

    expect(document.body.textContent).toContain("平台");
    expect(document.body.textContent).toContain("Hacker News");
    expect(document.body.textContent).toContain("热榜");
    const facts = document.body.querySelector(".ideas-card-facts");
    expect(facts?.querySelector(".ideas-platform-fact")?.textContent).toBe("Hacker News · Top");
    expect(facts?.querySelector(".is-time dt")?.textContent).toBe("热点时间");
    expect(facts?.querySelector(".is-time dd")?.textContent).toContain("2026-06-30");
    expect(facts?.textContent).not.toMatch(/发布时间|更新时间/);
    expect(document.body.textContent).not.toContain("原始热度");
    expect(document.body.textContent).toContain("2026-07-01");
    expect(document.body.querySelector(".ideas-news-primary-signal strong")?.textContent).toBe("92.6");
    expect(document.body.textContent).not.toContain("平台热度");
    expect(document.body.querySelector(".ideas-platform-fact .platform-avatar.is-tiny")).toBeTruthy();
    expect(
      document.body.querySelector(".ideas-detail-header-context .platform-avatar")
    ).toBeNull();
    expect(document.body.textContent).toContain("近 1 小时上升 6 位");
    expect(document.body.querySelector(".ideas-news-rank-tile .ideas-news-rank-number")).toBeTruthy();
    expect(document.body.querySelector(".ideas-news-row .hotspot-cover")).toBeNull();
    expect(document.body.textContent).not.toContain("封面覆盖");
    expect(document.body.textContent).not.toContain("缓存 fallback");
  });

  it.each([
    { metricJson: '{"hot":1380000}' },
    { metricType: "points", rawHeatText: "128 points" },
    { rawHeatValue: 128 },
    {},
  ])("shows the hotlist channel and omits the raw heat row for %o", async (metrics) => {
    const { host } = mountView({
      id: 101,
      title: "热点标题",
      platformChannels: [{ platformName: "微博", channelName: "实时热搜", ...metrics }],
    }, () => {}, {}, undefined, undefined, undefined, { activePlatform: "platform:1011" });
    await nextTick();

    const card = host.querySelector(".ideas-news-row");
    expect(card?.querySelector(".is-platform dt")?.textContent).toBe("来源");
    expect(card?.querySelector(".ideas-source-name")?.textContent).toBe("微博 · 实时热搜");
    expect(card?.querySelector(".ideas-source-name .platform-avatar.is-tiny")).toBeTruthy();
    expect(card?.textContent).not.toContain("热榜渠道");
    expect(card?.textContent).not.toMatch(/原始热度|暂无原始指标|138万|128/);
  });

  it("keeps original and topic actions separate from the card detail click", async () => {
    const details: InspirationIdea[] = [];
    const originals: InspirationIdea[] = [];
    const expansions: InspirationIdea[] = [];
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      tags: ["AI"],
    };
    const { host } = mountView(
      idea,
      (item) => details.push(item),
      {},
      () => {},
      () => {},
      () => {},
      {},
      (item) => originals.push(item),
      (item) => expansions.push(item)
    );

    const originalButton = Array.from(host.querySelectorAll("button")).find((button) =>
      button.textContent?.includes("查看原文")
    );
    const topicButton = Array.from(host.querySelectorAll("button")).find((button) =>
      button.textContent?.includes("话题拓展")
    );
    originalButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    topicButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    await nextTick();

    expect(originalButton).toBeTruthy();
    expect(topicButton).toBeTruthy();
    expect(originals).toHaveLength(1);
    expect(expansions).toHaveLength(1);
    expect(details).toHaveLength(0);
  });

  it("does not render fabricated change or ranking labels for untracked news items", async () => {
    mountView(
      {
        id: 101,
        title: "罗马仕再变更股东",
        summary: "工商信息更新。",
        source: "36氪快讯",
        heatScore: 65.3112,
        fitLabel: "科技",
        rankNo: 3,
        rankDelta: 0,
        rankDelta1h: 0,
        channelCoverageCount: 1,
        tags: ["科技"],
      },
      () => {},
      {}
    );

    await nextTick();

    expect(document.body.textContent).toContain("观察");
    expect(document.body.textContent).toContain("暂未形成趋势");
    expect(document.body.textContent).toContain("全网排名");
    expect(document.body.querySelector(".ideas-news-primary-signal strong")?.textContent).toBe("65.31");
    expect(document.body.querySelector(".ideas-news-primary-signal")?.textContent).not.toContain("#3");
    expect(document.body.textContent).not.toContain("+5%");
    expect(document.body.textContent).not.toContain("+9%");
    expect(document.body.textContent).not.toContain("排名信号");
    expect(document.body.textContent).not.toContain("估算趋势");
  });

  it("uses the Pip Studio global heat rank in the all-platform hotlist", async () => {
    const detailScopes: string[] = [];
    mountView(
      {
        id: 101,
        title: "全网热点",
        summary: "跨平台归一化后的热点。",
        source: "Hacker News",
        heatRankNo: 17,
        heatScore: 136.42,
        sourceLabels: ["Hacker News · Top", "微博 · 热搜", "微博 · 要闻"],
        rankNo: 3,
        platformChannels: [{ platformName: "Hacker News", channelName: "Top", rankNo: 3 }],
      },
      (_item, rankScope) => detailScopes.push(rankScope),
      { channels: [
        { label: "Hacker News · Top", platformLogoUrl: "/logos/hn.png" },
        { label: "微博 · 热搜", platformLogoUrl: "/logos/weibo.png" },
        { label: "微博 · 要闻", platformLogoUrl: "/logos/weibo.png" },
      ] }
    );

    await nextTick();

    const rankSignal = document.body.querySelector(".ideas-news-primary-signal");
    const sources = [...document.body.querySelectorAll(".ideas-platform-fact .ideas-source-name")];
    expect(sources.map((source) => source.textContent)).toEqual(["Hacker News · Top", "微博 · 热搜", "微博 · 要闻"]);
    expect(sources.map((source) => source.querySelector("img")?.getAttribute("src")))
      .toEqual(["/logos/hn.png", "/logos/weibo.png", "/logos/weibo.png"]);
    expect(document.body.querySelector(".ideas-card-facts .is-channel")).toBeNull();
    expect(document.body.querySelector(".ideas-news-rank-number")?.textContent).toBe("17");
    expect(rankSignal?.querySelector("span")?.textContent).toBe("全网热度");
    expect(rankSignal?.querySelector("strong")?.textContent).toBe("136.42");
    document.body.querySelector<HTMLElement>(".ideas-news-row")?.click();
    expect(detailScopes).toEqual(["global"]);
  });

  it.each([[undefined, "未记录"], [0, "0"]] as const)("renders global heat %s as %s", async (heatScore, expected) => {
    mountView({ id: 101, title: "热点", heatRankNo: 17, heatScore }, () => {});
    await nextTick();
    expect(document.body.querySelector(".ideas-news-primary-signal strong")?.textContent).toBe(expected);
  });

  it("uses the selected platform rank instead of the global heat rank", async () => {
    const detailScopes: string[] = [];
    mountView(
      {
        id: 101,
        title: "平台热点",
        summary: "平台权威快照中的热点。",
        source: "Hacker News",
        heatRankNo: 17,
        rankNo: 3,
        platformLogoUrl: "/logos/hn.png",
        imageUrl: "https://img.example.com/hn-cover.png",
        platformChannels: [{ platformName: "Hacker News", channelName: "Top", rankNo: 3 }],
      },
      (_item, rankScope) => detailScopes.push(rankScope),
      {
        hotspotDetailOpen: true,
        hotspotDetail: { item: { id: 101, title: "平台热点" }, industries: [], channelOccurrences: [] },
      },
      () => {},
      () => {},
      () => {},
      {
        activePlatform: "platform:1011",
      }
    );

    await nextTick();

    const rankSignal = document.body.querySelector(".ideas-news-primary-signal");
    expect(rankSignal?.textContent).toContain("平台排名");
    expect(rankSignal?.textContent).toContain("#3");
    expect(rankSignal?.textContent).not.toContain("#17");
    expect(document.body.querySelector(".ideas-news-rank-tile, .ideas-detail-rank-tile")).toBeNull();
    for (const selector of [".ideas-news-cover", ".ideas-detail-cover"]) {
      const image = document.body.querySelector(`${selector} > img`);
      expect(image?.getAttribute("src")).toBe("https://img.example.com/hn-cover.png");
      image?.dispatchEvent(new Event("error"));
      await nextTick();
      expect(document.body.querySelector(`${selector} .hotspot-cover__platform-logo`)?.getAttribute("src"))
        .toContain("/logos/hn.png");
    }
    document.body.querySelector<HTMLElement>(".ideas-news-row")?.click();
    expect(detailScopes).toEqual(["channel"]);
  });

  it("does not render the legacy article preview inside hotspot detail", async () => {
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      tags: ["AI"],
    };
    mountView(
      idea,
      () => {},
      {
        hotspotDetailOpen: true,
        hotspotDetail: {
          item: {
            id: 101,
            title: "OpenAI releases agent workflow",
            summary: "Agent workflow coverage across platforms.",
            channelName: "Hacker News",
            url: "https://news.ycombinator.com/item?id=101",
          },
          industries: [],
          channelOccurrences: [],
        },
        hotspotArticlePreview: {
          itemId: 101,
          title: "OpenAI releases agent workflow",
          summary: "原文摘要",
          excerpts: ["可引用片段"],
          riskTips: ["核对原文事实"],
          extractStatus: "success",
          extractConfidence: 0.91,
          cacheStatus: "miss",
        },
      },
      () => {},
      () => {},
      () => {},
    );

    await nextTick();

    expect(document.body.textContent).not.toContain("原文摘要");
    expect(document.body.textContent).not.toContain("可引用片段");
    expect(document.body.textContent).toContain("暂无来源");
    expect(document.body.textContent).toContain("原文");
    expect(document.body.textContent).not.toContain("缓存 miss");
    expect(document.body.textContent).not.toContain("抽取 success");
    expect(document.body.textContent).not.toContain("置信度 91%");
    expect(document.body.querySelector(".ideas-detail-header-actions")).toBeNull();
    expect(document.body.querySelector("[aria-label='查看热点原文']")).toBeNull();
    expect(document.body.querySelector("[aria-label='拓展热点话题']")).toBeNull();
  });

  it("renders a legacy expansion and adopts its selected direction", async () => {
    const selected: unknown[] = [];
    const idea: InspirationIdea = {
      id: 101,
      title: "OpenAI releases agent workflow",
      summary: "Agent workflow coverage across platforms.",
      source: "Hacker News",
      tags: ["AI"],
    };
    mountView(
      idea,
      () => {},
      {
        hotspotDetailOpen: true,
        hotspotDetail: {
          item: {
            id: 101,
            title: "OpenAI releases agent workflow",
            summary: "Agent workflow coverage across platforms.",
            channelName: "Hacker News",
            url: "https://news.ycombinator.com/item?id=101",
          },
          industries: [],
          channelOccurrences: [],
        },
        hotspotExpansions: [
          {
            sessionId: "session-001",
            generationStatus: "completed",
            items: [
              {
                sessionItemId: 1,
                topicTitle: "AI Agent 会改写内容团队分工吗",
                angleType: "行业解读",
                recommendedPlatformKey: "wechat",
                contentForm: "公众号文章",
                targetAudience: "内容团队负责人",
                coreViewpoint: "Agent 会先改变内容生产协作方式。",
                outline: ["先讲事件", "再讲影响"],
                riskTips: ["避免夸大模型能力"],
                selected: false,
              },
            ],
          },
        ],
      },
      () => {},
      () => {},
      () => {},
      { "onAdopt-hotspot": (payload: HotspotAdoptionAction) => selected.push(payload) }
    );

    await nextTick();
    const expansionButton = Array.from(
      document.body.querySelectorAll<HTMLButtonElement>(".ideas-news-actions button")
    ).find((button) => button.textContent?.includes("话题拓展"));
    expect(expansionButton?.disabled).toBe(false);
    expansionButton?.click();
    await nextTick();
    await nextTick();

    expect(document.body.textContent).toContain("AI Agent 会改写内容团队分工吗");
    expect(document.body.textContent).toContain("Agent 会先改变内容生产协作方式。");
    expect(document.body.textContent).toContain("先讲事件");

    const createButton = Array.from(document.body.querySelectorAll("button")).find((button) =>
      button.textContent?.includes("用选中方向创作")
    );
    createButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

    expect(createButton).toBeTruthy();
    expect(selected[0]).toMatchObject({ sessionId: "session-001", candidateId: "1" });
  });
});

function mountView(
  idea: InspirationIdea,
  onOpenHotspotDetail: (item: InspirationIdea, rankScope: "global" | "channel") => void,
  stateOverrides: Partial<IdeasState> = {},
  onSelectHotspotExpansionItem: (payload: unknown) => void = () => {},
  onRefreshHotspots: () => void = () => {},
  onPreviewHotspotArticle: () => void = () => {},
  propOverrides: Partial<InstanceType<typeof IdeasPageView>["$props"]> = {},
  onOpenIdea: (item: InspirationIdea) => void = () => {},
  onOpenHotspotExpansion: (item: InspirationIdea) => void = () => {},
  onSelectHotspotSource: (channelItemId: string | number) => void = () => {},
  onFetchHotspotSourceContent: (channelItemId: string | number) => void = () => {}
): MountedView {
  const host = document.createElement("div");
  const state: IdeasState = {
    loading: false,
    loadingMore: false,
    shuffling: false,
    filling: false,
    error: "",
    items: [idea],
    channels: [],
    industries: [],
    pagination: { hasMore: false, limit: 10, nextOffset: 1, offset: 0, total: 1 },
    hotspotCacheStatus: "",
    hotspotFetchedAt: "",
    hotspotPartial: false,
    hotspotStaleAt: "",
    hotspotFailedChannels: [],
    hotspotRefreshRecommended: false,
    hotspotRefreshLoading: false,
    hotspotNextRefreshAt: "",
    hotspotRateLimited: false,
    hotspotCooldownSeconds: 0,
    hotspotRetryAfterAt: "",
    hotspotChannelHealthSummary: {},
    hotspotLastRefreshSummary: {},
    hotspotDetailOpen: false,
    hotspotDetailLoading: false,
    hotspotDetailError: "",
    hotspotDetail: null,
    hotspotSourceDetail: null,
    hotspotSourceError: "",
    hotspotSourceItemId: undefined,
    hotspotSourceLoading: false,
    hotspotArticlePreviewLoading: false,
    hotspotArticlePreviewError: "",
    hotspotArticlePreview: null,
    hotspotTrendLoading: false,
    hotspotTrendError: "",
    hotspotTrend: null,
    hotspotExpansionLoading: false,
    hotspotExpansionError: "",
    hotspotExpansions: [],
    hotspotExpansionGenerating: false,
    hotspotExpansionSelecting: false,
    ...stateOverrides,
  };
  const app = createApp({
    render: () =>
      h(IdeasPageView, {
        activeChannel: "all",
        activeIndustry: "all",
        activePlatform: "all",
        activeSort: "heatChange",
        channelOptions: [],
        hasItems: true,
        heatLabel: () => "88",
        heatSourceLabel: () => "来源排名",
        ideaColumns: [[{ item: idea, index: 0 }]],
        ideaImage: () => "",
        ideaTags: () => ["AI"],
        ideaTime: () => "刚刚",
        ideaTitle: (item: InspirationIdea) => String(item.title || ""),
        ideaUrl: () => "https://news.ycombinator.com/item?id=101",
        industryOptions: [],
        searchKeyword: "",
        sourceLabel: () => "Hacker News",
        state,
        platformOptions: [],
        workspaceId: "1",
        identity: "1:test",
        authenticated: true,
        writable: true,
        publishedEnd: "",
        publishedStart: "",
        onCloseHotspotDetail: () => {},
        onOpenIdea,
        onOpenHotspotDetail,
        onOpenHotspotExpansion,
        onPreviewHotspotArticle,
        onRefreshHotspots,
        onSelectHotspotExpansionItem,
        onSelectHotspotSource,
        onFetchHotspotSourceContent,
        ...propOverrides,
      }),
  });
  app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: "/", component: IdeasPageView }] }));
  document.body.appendChild(host);
  app.mount(host);
  return { app, host };
}
