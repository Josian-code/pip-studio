import { createApp, h, nextTick, type App } from "vue";
import { routeLocationKey, routerKey } from "vue-router";
import { afterEach, describe, expect, it } from "vitest";

import AdminPageView from "./AdminPageView.vue";
import type { AdminPayload } from "../api";

type MountedAdminView = {
  app: App;
  events: string[];
  host: HTMLDivElement;
};

type RouteOverride = {
  name?: string;
  params?: Record<string, string>;
  path?: string;
  query?: Record<string, string>;
};

describe("AdminPageView inspiration news administration", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("renders platform administration without old worker topic or enrichment sections", () => {
    const { app, events, host } = mountView();

    try {
      expect(host.textContent).toContain("资讯选题");
      expect(host.textContent).toContain("资讯平台");
      expect(host.textContent).toContain("基础配置");
      expect(host.textContent).toContain("平台 1");
      expect(host.textContent).toContain("渠道 1");
      expect(host.textContent).toContain("BBC");
      expect(host.textContent).toContain("24h 抓取 / 新增");
      expect(host.textContent).not.toContain("Worker");
      expect(host.textContent).not.toContain("话题合并");
      expect(host.textContent).not.toContain("增强修正");

      const reloadButton = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("刷新数据"),
      );
      reloadButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      expect(events).toContain("reload-platforms");
    } finally {
      app.unmount();
    }
  });

  it("renders the administration shell while initial data is loading", () => {
    const { app, host } = mountView(
      {},
      {
        inspirationNewsPlatforms: [],
        inspirationNewsPlatformsLoading: true,
        inspirationNewsPlatformsTotal: 0,
        loading: true,
        payload: null,
      },
    );

    try {
      expect(host.querySelector(".admin-inspiration-page")?.getAttribute("aria-busy")).toBe("true");
      expect(host.textContent).toContain("资讯选题");
      expect(host.textContent).toContain("资讯平台");
      expect(host.textContent).toContain("平台");
      expect(host.textContent).not.toContain("暂无数据");
      expect(host.querySelector(".app-workspace-loading")).toBeNull();
      expect(host.querySelector(".app-skeleton")).toBeNull();
    } finally {
      app.unmount();
    }
  });

  it("renders platform detail with channel diagnostics and recovery actions", async () => {
    const { app, events, host } = mountView({
      name: "AdminInspirationNewsPlatformDetail",
      params: { platformKey: "bbc" },
      path: "/admin/inspiration/news/platforms/bbc",
    });

    try {
      expect(host.textContent).toContain("BBC");
      expect(host.textContent).toContain("平台概览");
      expect(host.textContent).toContain("渠道配置");

      const sourceTab = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("渠道配置"),
      );
      sourceTab?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
      await nextTick();

      expect(host.textContent).toContain("BBC World");
      expect(host.textContent).toContain("刷新决策");
      expect(host.textContent).toContain("数据新鲜度");
      expect(host.textContent).toContain("失败证据");
      expect(host.textContent).not.toContain("编辑");
      expect(host.textContent).not.toContain("补采");

      const recoverButton = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("重新采集"),
      );
      recoverButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      const replayButton = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("离线回放"),
      );
      replayButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      expect(events).toContain("recover-channel:bbc-world");
      expect(events).toContain("replay-failure:7001");
    } finally {
      app.unmount();
    }
  });

  it("renders config profiles and emits config actions", () => {
    const { app, events, host } = mountView({
      path: "/admin/inspiration/news",
      query: { tab: "config" },
    });

    try {
      expect(host.textContent).toContain("配置版本");
      expect(host.textContent).toContain("heat-v1");
      expect(host.textContent).toContain("热度算法");
      expect(host.textContent).not.toContain("AI 拓展");

      const reloadButton = Array.from(host.querySelectorAll("button")).find((button) =>
        button.textContent?.includes("刷新配置"),
      );
      reloadButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));

      expect(events).toContain("reload-settings");
    } finally {
      app.unmount();
    }
  });
});

function mountView(
  routeOverride: RouteOverride = {},
  stateOverride: Partial<ReturnType<typeof baseState>> = {},
): MountedAdminView {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const events: string[] = [];
  const route = {
    name: routeOverride.name || "AdminInspirationNews",
    params: routeOverride.params || {},
    path: routeOverride.path || "/admin/inspiration/news",
    query: routeOverride.query || {},
  };
  const router = {
    push: (to: unknown) => events.push(`push:${JSON.stringify(to)}`),
    replace: (to: unknown) => events.push(`replace:${JSON.stringify(to)}`),
  };
  const app = createApp({
    render() {
      return h(AdminPageView, {
        hotspotIndustryCorrectionForm: {
          industryKeysText: "",
          itemId: "",
        },
        hotspotParserPolicyForm: {
          channelId: "",
          channelKey: "",
          channelName: "",
          fallbackEngine: "feedparser",
          primaryEngine: "rome",
          shadowEngine: "none",
        },
        hotspotChannelHealthColor: () => "green",
        hotspotChannelHealthLabel: () => "健康",
        hotspotChannelStatusColor: () => "green",
        hotspotChannelStatusLabel: () => "已启用",
        inspirationNewsConfigDraftForm: {
          changeReason: "",
          configJson: "{}",
          configType: "heat",
          configVersion: "",
          profileId: "",
          summary: "",
          title: "",
        },
        inspirationNewsPlatformFilters: {
          collectMode: "",
          collectionStatus: "",
          contentType: "",
          keyword: "",
          limit: 20,
          offset: 0,
          platformKey: "",
          region: "",
          status: "",
        },
        state: { ...baseState(), ...stateOverride },
        onCorrectHotspotItemIndustries: () => events.push("correct-industries"),
        onLoadInspirationNewsPlatformDetail: (platformKey: string) => events.push(`load-detail:${platformKey}`),
        onCloseHotspotFailureReplay: () => events.push("close-failure-replay"),
        onCloseHotspotParserPolicy: () => events.push("close-parser-policy"),
        onOpenInspirationNewsConfigDraft: () => events.push("open-config-draft"),
        onOpenHotspotParserPolicy: () => events.push("open-parser-policy"),
        onPreviewInspirationNewsConfigImpact: () => events.push("preview-config"),
        onPublishInspirationNewsConfigProfile: () => events.push("publish-config"),
        onRecoverHotspotChannel: (channel: { channelKey?: string }) =>
          events.push(`recover-channel:${channel.channelKey || ""}`),
        onReplayHotspotFailure: (channel: { lastCollectRecordId?: string | number }) =>
          events.push(`replay-failure:${channel.lastCollectRecordId || ""}`),
        onReloadInspirationNewsPlatformItems: () => events.push("reload-items"),
        onReloadInspirationNewsPlatforms: () => events.push("reload-platforms"),
        onReloadInspirationNewsPlatformRuns: () => events.push("reload-runs"),
        onReloadInspirationNewsSettings: () => events.push("reload-settings"),
        onRollbackInspirationNewsConfigProfile: () => events.push("rollback-config"),
        onRollbackHotspotParserPolicy: () => events.push("rollback-parser-policy"),
        onSaveInspirationNewsConfigDraft: () => events.push("save-config"),
        onSaveHotspotParserPolicy: () => events.push("save-parser-policy"),
        onUpdateHotspotIndustryCorrectionField: () => events.push("update-industry"),
        onUpdateHotspotParserPolicyField: () => events.push("update-parser-policy"),
        onUpdateInspirationNewsConfigDraftField: () => events.push("update-config"),
        onUpdateInspirationNewsPlatformFilter: () => events.push("update-platform-filter"),
      });
    },
  });
  app.provide(routeLocationKey, route as never);
  app.provide(routerKey, router as never);
  app.mount(host);
  return { app, events, host };
}

function baseState() {
  return {
    error: "",
    hotspotIndustryCorrectionResult: null,
    hotspotIndustryCorrectionSaving: false,
    hotspotChannelRecoveringKey: "",
    hotspotChannels: [
      {
        activationStatus: "failed",
        collectable: true,
        collectMode: "rss",
        dataFreshnessTime: "2026-07-08T09:55:00",
        dataStalenessSeconds: 300,
        dataStalenessStatus: "fresh",
        effectiveRefreshIntervalSeconds: 300,
        failureEvidenceAvailable: true,
        failureEvidenceContentType: "application/rss+xml",
        failureEvidenceExpiresTime: "2026-07-09T10:00:00",
        failureEvidenceSizeBytes: 4096,
        healthStatus: "healthy",
        homeUrl: "https://bbc.com",
        lastCollectRecordId: 7001,
        lastFetchedCount: 20,
        lastInsertedCount: 5,
        lastRunFinishedTime: "2026-07-08T10:00:00",
        lastRunStatus: "success",
        manualRequired: true,
        manualRequiredReason: "连续失败等待人工恢复",
        nextCollectTime: "2026-07-08T10:05:00",
        platformKey: "bbc",
        recoveryAvailable: true,
        refreshReasonCode: "failure_backoff",
        channelKey: "bbc-world",
        channelName: "BBC World",
        sourceTopN: 30,
        status: "enabled",
      },
    ],
    hotspotChannelsError: "",
    hotspotChannelsLoading: false,
    hotspotChannelsTotal: 1,
    hotspotFailureReplayError: "",
    hotspotFailureReplayLoadingRecordId: "",
    hotspotFailureReplayOpen: false,
    hotspotFailureReplayResult: null,
    hotspotParserPolicyChannel: null,
    hotspotParserPolicyError: "",
    hotspotParserPolicyOpen: false,
    hotspotParserPolicyRollingBack: false,
    hotspotParserPolicySaving: false,
    hotspotParserRuntime: null,
    hotspotParserRuntimeError: "",
    hotspotParserRuntimeLoading: false,
    inspirationNewsPlatforms: [
      {
        activeHotspotCount: 12,
        collectionStatus: "normal",
        contentType: "news",
        activeChannelCount: 1,
        fetchedCount24h: 20,
        healthStatus: "healthy",
        insertedCount24h: 5,
        language: "en",
        openRiskCount: 0,
        platformKey: "bbc",
        platformName: "BBC",
        qualityLevel: "stable",
        qualityScore: 90,
        region: "international",
        channelCount: 1,
      },
    ],
    inspirationNewsPlatformsError: "",
    inspirationNewsPlatformsLimit: 20,
    inspirationNewsPlatformsLoading: false,
    inspirationNewsPlatformsOffset: 0,
    inspirationNewsPlatformsTotal: 1,
    inspirationNewsPlatformItems: [
      {
        channelItemId: 9001,
        channelKey: "bbc-world",
        itemId: 1001,
        heatScore: 88,
        latestRank: 1,
        platformKey: "bbc",
        title: "BBC headline",
      },
    ],
    inspirationNewsPlatformItemsError: "",
    inspirationNewsPlatformItemsLimit: 30,
    inspirationNewsPlatformItemsLoading: false,
    inspirationNewsPlatformItemsOffset: 0,
    inspirationNewsPlatformItemsTotal: 1,
    inspirationNewsPlatformRuns: [
      {
        channelKey: "bbc-world",
        fetchedCount: 20,
        finishedTime: "2026-07-08T10:00:00",
        insertedCount: 5,
        runId: 7001,
        status: "success",
      },
    ],
    inspirationNewsPlatformRunsError: "",
    inspirationNewsPlatformRunsLimit: 30,
    inspirationNewsPlatformRunsLoading: false,
    inspirationNewsPlatformRunsOffset: 0,
    inspirationNewsPlatformRunsTotal: 1,
    inspirationNewsSettings: {
      activeVersion: "heat-v1",
      heatVersion: "heat-v1",
      publicHotspotRetentionDays: 90,
      sections: [
        {
          entries: [{ key: "rank", label: "排名档位", value: "enabled" }],
          key: "heat",
          status: "published",
          title: "热度算法",
        },
      ],
      sourceTopNDefault: 30,
    },
    inspirationNewsSettingsError: "",
    inspirationNewsSettingsLoading: false,
    inspirationNewsConfigDraftOpen: false,
    inspirationNewsConfigDraftSaving: false,
    inspirationNewsConfigImpactPreview: null,
    inspirationNewsConfigPreviewing: false,
    inspirationNewsConfigProfiles: [
      {
        configType: "heat",
        configVersion: "heat-v1",
        profileId: 1,
        status: "draft",
        title: "热度算法",
      },
    ],
    inspirationNewsConfigProfilesArchivedCount: 0,
    inspirationNewsConfigProfilesDraftCount: 1,
    inspirationNewsConfigProfilesError: "",
    inspirationNewsConfigProfilesLoading: false,
    inspirationNewsConfigProfilesPublishedCount: 0,
    inspirationNewsConfigProfilesTotal: 1,
    inspirationNewsConfigPublishingId: "",
    inspirationNewsConfigRollingBackId: "",
    loading: false,
    payload: { metrics: {}, queueStats: {}, tasks: [], users: [] } as AdminPayload | null,
  };
}
