import { createApp, nextTick, type App } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { useAdminPageRuntime } from "./useAdminPageRuntime";

const apiMocks = vi.hoisted(() => ({
  correctAdminHotspotItemIndustries: vi.fn(),
  getAdminHotspotAuditDetail: vi.fn(),
  getAdminHotspotParserRuntime: vi.fn(),
  getAdminInspirationNewsSettings: vi.fn(),
  getAdminPayload: vi.fn(),
  listAdminInspirationNewsConfigProfiles: vi.fn(),
  listAdminInspirationNewsPlatformItems: vi.fn(),
  listAdminInspirationNewsPlatforms: vi.fn(),
  listAdminInspirationNewsPlatformRuns: vi.fn(),
  listAdminHotspotAudits: vi.fn(),
  listAdminHotspotChannels: vi.fn(),
  previewAdminInspirationNewsConfigImpact: vi.fn(),
  publishAdminInspirationNewsConfigProfile: vi.fn(),
  recoverAdminHotspotChannel: vi.fn(),
  replayAdminHotspotFailure: vi.fn(),
  rollbackAdminHotspotParserPolicy: vi.fn(),
  rollbackAdminInspirationNewsConfigProfile: vi.fn(),
  requeueAdminTasks: vi.fn(),
  saveAdminChannel: vi.fn(),
  saveAdminInspirationNewsConfigDraft: vi.fn(),
  saveQueueSettings: vi.fn(),
  updateAdminHotspotParserPolicy: vi.fn(),
}));

const streamMocks = vi.hoisted(() => ({
  createSseConnection: vi.fn(() => ({ close: vi.fn() })),
}));

vi.mock("../../api/admin.api", () => apiMocks);
vi.mock("@/shared/api/stream", () => streamMocks);

interface MountedRuntime {
  app: App;
  runtime: ReturnType<typeof useAdminPageRuntime>;
}

function mountRuntime(): MountedRuntime {
  let runtime: ReturnType<typeof useAdminPageRuntime> | null = null;
  const app = createApp({
    setup() {
      runtime = useAdminPageRuntime({
        notify: { error: vi.fn(), success: vi.fn() },
        refreshShellSession: vi.fn(),
        router: { push: vi.fn(), replace: vi.fn() },
      });
      return () => null;
    },
  });
  const container = document.createElement("div");
  app.mount(container);
  if (!runtime) throw new Error("runtime not mounted");
  return { app, runtime };
}

describe("useAdminPageRuntime inspiration news", () => {
  let mounted: MountedRuntime | null = null;

  beforeEach(() => {
    vi.clearAllMocks();
    apiMocks.getAdminPayload.mockResolvedValue({
      metrics: {},
      queueSettings: {},
      queueStats: {},
      tasks: [],
      users: [],
    });
    apiMocks.listAdminInspirationNewsPlatforms.mockResolvedValue({
      items: [{ channelCount: 1, platformKey: "reuters", platformName: "Reuters" }],
      limit: 20,
      offset: 0,
      total: 1,
    });
    apiMocks.listAdminHotspotChannels.mockResolvedValue({
      items: [{ channelKey: "reuters-world", channelName: "World RSS", platformKey: "reuters" }],
      limit: 50,
      offset: 0,
      total: 1,
    });
    apiMocks.listAdminInspirationNewsPlatformItems.mockResolvedValue({
      items: [{ channelItemId: 90001, itemId: 1001, platformKey: "reuters", title: "Reuters headline" }],
      limit: 30,
      offset: 0,
      total: 1,
    });
    apiMocks.listAdminInspirationNewsPlatformRuns.mockResolvedValue({
      items: [{ channelKey: "reuters-world", runId: 7001, status: "success" }],
      limit: 30,
      offset: 0,
      total: 1,
    });
    apiMocks.getAdminInspirationNewsSettings.mockResolvedValue({ activeVersion: "heat-v1" });
    apiMocks.getAdminHotspotParserRuntime.mockResolvedValue({
      available: true,
      configurationStatus: "available",
      enabled: true,
    });
    apiMocks.listAdminInspirationNewsConfigProfiles.mockResolvedValue({
      archivedCount: 0,
      draftCount: 1,
      items: [{ configType: "heat", configVersion: "heat-v1", profileId: 1, status: "draft" }],
      publishedCount: 0,
      total: 1,
    });
    apiMocks.correctAdminHotspotItemIndustries.mockResolvedValue({
      itemId: 1001,
      industries: [{ key: "ai", label: "AI" }],
      message: "ok",
    });
    apiMocks.recoverAdminHotspotChannel.mockResolvedValue({
      channelKey: "reuters-world",
      commandId: 8001,
      commandStatus: "confirmed",
      jobId: 9001,
      jobStatus: "queued",
      message: "渠道恢复采集任务已提交",
      traceId: "trace-recover",
    });
    apiMocks.replayAdminHotspotFailure.mockResolvedValue({
      channelKey: "reuters-world",
      collectMode: "rss",
      collectRecordId: 7001,
      diagnosticJson: "{\"networkAccessed\":false}",
      itemCount: 2,
      networkAccessed: false,
      parserVersion: "current",
      sampleTitles: ["title-a", "title-b"],
      success: true,
    });
    apiMocks.rollbackAdminHotspotParserPolicy.mockResolvedValue({
      fallbackEngine: "none",
      primaryEngine: "rome",
      shadowEngine: "none",
    });
    apiMocks.updateAdminHotspotParserPolicy.mockResolvedValue({
      fallbackEngine: "feedparser",
      primaryEngine: "rome",
      shadowEngine: "none",
    });
    mounted = mountRuntime();
  });

  afterEach(() => {
    mounted?.app.unmount();
    mounted = null;
  });

  it("loads platform detail from platform, channel, item and collect-record endpoints", async () => {
    await mounted?.runtime.loadInspirationNewsPlatformDetail("reuters");
    await nextTick();

    expect(apiMocks.listAdminInspirationNewsPlatforms).toHaveBeenCalledWith({
      platformKey: "reuters",
      limit: 1,
      offset: 0,
    });
    expect(apiMocks.listAdminHotspotChannels).toHaveBeenCalledWith({
      limit: 200,
      offset: 0,
      platformKey: "reuters",
    });
    expect(apiMocks.listAdminInspirationNewsPlatformItems).toHaveBeenCalledWith({
      limit: 200,
      offset: 0,
      platformKey: "reuters",
    });
    expect(apiMocks.listAdminInspirationNewsPlatformRuns).toHaveBeenCalledWith({
      limit: 200,
      offset: 0,
      platformKey: "reuters",
    });
  });

  it("loads config profile data without old governance endpoints", async () => {
    await mounted?.runtime.loadInspirationNewsConfig();
    await nextTick();

    expect(apiMocks.getAdminInspirationNewsSettings).toHaveBeenCalledTimes(1);
    expect(apiMocks.listAdminInspirationNewsConfigProfiles).toHaveBeenCalledTimes(1);
    expect(Object.keys(apiMocks).some((key) => key.includes("Worker") || key.includes("Risk"))).toBe(false);
  });

  it("submits hotspot industry correction only through item industry API", async () => {
    mounted!.runtime.hotspotIndustryCorrectionForm.itemId = "1001";
    mounted!.runtime.hotspotIndustryCorrectionForm.industryKeysText = "ai, tech";

    await mounted?.runtime.correctHotspotItemIndustries();

    expect(apiMocks.correctAdminHotspotItemIndustries).toHaveBeenCalledWith("1001", {
      industryKeys: ["ai", "tech"],
    });
  });

  it("recovers a channel through the standard retry API and refreshes diagnostics", async () => {
    await mounted?.runtime.recoverHotspotChannel({
      channelKey: "reuters-world",
      platformKey: "reuters",
    });

    expect(apiMocks.recoverAdminHotspotChannel).toHaveBeenCalledWith({
      channelKey: "reuters-world",
    });
    expect(apiMocks.listAdminHotspotChannels).toHaveBeenCalledWith({
      limit: 200,
      offset: 0,
      platformKey: "reuters",
    });
    expect(apiMocks.listAdminInspirationNewsPlatformRuns).toHaveBeenCalledWith({
      limit: 200,
      offset: 0,
      platformKey: "reuters",
    });
    expect(mounted?.runtime.state.hotspotChannelRecoveringKey).toBe("");
  });

  it("replays failure evidence offline and clears the result when closed", async () => {
    await mounted?.runtime.replayHotspotFailure({
      channelKey: "reuters-world",
      lastCollectRecordId: 7001,
    });

    expect(apiMocks.replayAdminHotspotFailure).toHaveBeenCalledWith({
      collectRecordId: 7001,
      parserVersion: "current",
    });
    expect(mounted?.runtime.state.hotspotFailureReplayOpen).toBe(true);
    expect(mounted?.runtime.state.hotspotFailureReplayResult?.networkAccessed).toBe(false);

    mounted?.runtime.closeHotspotFailureReplay();

    expect(mounted?.runtime.state.hotspotFailureReplayOpen).toBe(false);
    expect(mounted?.runtime.state.hotspotFailureReplayResult).toBeNull();
  });
});
