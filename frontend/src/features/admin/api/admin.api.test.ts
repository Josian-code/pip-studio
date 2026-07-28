import { beforeEach, describe, expect, it, vi } from "vitest";

import { apiGet, apiPostJson } from "@/shared/api/request";

import {
  correctAdminHotspotItemIndustries,
  getAdminHotspotAuditDetail,
  getAdminInspirationNewsSettings,
  listAdminInspirationNewsConfigProfiles,
  listAdminInspirationNewsPlatformItems,
  listAdminInspirationNewsPlatforms,
  listAdminInspirationNewsPlatformRuns,
  listAdminHotspotAudits,
  listAdminHotspotChannels,
  previewAdminInspirationNewsConfigImpact,
  publishAdminInspirationNewsConfigProfile,
  rollbackAdminInspirationNewsConfigProfile,
  saveAdminInspirationNewsConfigDraft,
  type AdminHotspotAuditQuery,
  type AdminHotspotIndustryCorrectionPayload,
  type AdminHotspotChannelQuery,
  type AdminInspirationNewsConfigProfilePayload,
  type AdminInspirationNewsPlatformQuery,
} from "./admin.api";

vi.mock("@/shared/api/request", () => ({
  apiGet: vi.fn(),
  apiPostJson: vi.fn().mockResolvedValue({ ok: true }),
}));

const getMock = vi.mocked(apiGet);
const postJsonMock = vi.mocked(apiPostJson);

describe("admin inspiration news api", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("queries platform channels with channel filters", async () => {
    const query: AdminHotspotChannelQuery = {
      collectMode: "rss",
      keyword: "reddit",
      limit: 20,
      offset: 0,
      platformKey: "reddit",
      status: "enabled",
    };

    await listAdminHotspotChannels(query);

    expect(getMock).toHaveBeenCalledWith("/admin/inspiration/news/platform-channels", { query });
  });

  it("queries platform aggregation, items and collect records", async () => {
    const query: AdminInspirationNewsPlatformQuery = {
      collectMode: "json",
      collectionStatus: "normal",
      contentType: "news",
      keyword: "daily",
      limit: 20,
      offset: 0,
      region: "global",
      status: "enabled",
    };

    await listAdminInspirationNewsPlatforms(query);
    await listAdminInspirationNewsPlatformItems({ limit: 30, offset: 0, platformKey: "bbc" });
    await listAdminInspirationNewsPlatformRuns({ limit: 30, offset: 0, platformKey: "bbc" });

    expect(getMock).toHaveBeenCalledWith("/admin/inspiration/news/platforms", { query });
    expect(getMock).toHaveBeenCalledWith("/admin/inspiration/news/platform-items", {
      query: { limit: 30, offset: 0, platformKey: "bbc" },
    });
    expect(getMock).toHaveBeenCalledWith("/admin/inspiration/news/platform-runs", {
      query: { limit: 30, offset: 0, platformKey: "bbc" },
    });
  });

  it("manages inspiration news config profiles", async () => {
    const payload: AdminInspirationNewsConfigProfilePayload = {
      configJson: "{\"rankBuckets\":[]}",
      configType: "heat",
      summary: "平台内排名为主。",
      title: "热度算法",
    };

    await getAdminInspirationNewsSettings();
    await listAdminInspirationNewsConfigProfiles();
    await saveAdminInspirationNewsConfigDraft(payload);
    await previewAdminInspirationNewsConfigImpact(payload);
    await publishAdminInspirationNewsConfigProfile(3601);
    await rollbackAdminInspirationNewsConfigProfile({ reason: "回滚验证", targetProfileId: 3600 });

    expect(getMock).toHaveBeenCalledWith("/admin/inspiration/news/settings");
    expect(getMock).toHaveBeenCalledWith("/admin/inspiration/news/config-profiles");
    expect(postJsonMock).toHaveBeenCalledWith("/admin/inspiration/news/config/draft", payload);
    expect(postJsonMock).toHaveBeenCalledWith("/admin/inspiration/news/config/impact-preview", payload);
    expect(postJsonMock).toHaveBeenCalledWith("/admin/inspiration/news/config/publish", {}, { query: { profileId: 3601 } });
    expect(postJsonMock).toHaveBeenCalledWith("/admin/inspiration/news/config/rollback", {
      reason: "回滚验证",
      targetProfileId: 3600,
    });
  });

  it("queries audit list and detail", async () => {
    const query: AdminHotspotAuditQuery = {
      commandType: "admin.update_hotspot_channel",
      keyword: "reddit",
      limit: 20,
      offset: 0,
      status: "approved",
    };

    await listAdminHotspotAudits(query);
    await getAdminHotspotAuditDetail(901);

    expect(getMock).toHaveBeenCalledWith("/admin/inspiration/news/audits", { query });
    expect(getMock).toHaveBeenCalledWith("/admin/inspiration/news/audit/detail", { query: { commandId: 901 } });
  });

  it("submits hotspot item industry correction", async () => {
    const payload: AdminHotspotIndustryCorrectionPayload = {
      industryKeys: ["ai", "tech"],
    };

    await correctAdminHotspotItemIndustries(101, payload);

    expect(postJsonMock).toHaveBeenCalledWith(
      "/admin/inspiration/news/items/industry-correction",
      payload,
      {
        query: { itemId: 101 },
      },
    );
  });
});
