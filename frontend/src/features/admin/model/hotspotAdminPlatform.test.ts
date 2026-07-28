import { describe, expect, it } from "vitest";

import type { AdminHotspotChannel } from "../api";
import { buildHotspotPlatformCards } from "./hotspotAdminPlatform";

describe("buildHotspotPlatformCards", () => {
  it("groups channels by platform and keeps the worst operational signals", () => {
    const channels: AdminHotspotChannel[] = [
      {
        channelKey: "bbc-world",
        collectMode: "rss",
        collectable: true,
        healthStatus: "healthy",
        lastFetchedCount: 18,
        lastInsertedCount: 5,
        lastRunFinishedTime: "2026-07-08T09:10:00",
        lastUpdatedCount: 8,
        platformKey: "bbc",
        platformName: "BBC",
        qualityLevel: "stable",
        qualityScore: 92,
        status: "enabled",
      },
      {
        authRequired: true,
        channelKey: "bbc-video",
        collectable: false,
        collectionAllowed: false,
        collectMode: "html",
        healthStatus: "failed",
        lastFetchedCount: 0,
        lastInsertedCount: 0,
        lastRunFinishedTime: "2026-07-08T10:00:00",
        platformKey: "bbc",
        platformName: "BBC",
        qualityLevel: "risk",
        qualityScore: 40,
        status: "requires_auth",
        termsRisk: "high",
      },
      {
        channelKey: "hacker-news",
        collectMode: "json",
        collectable: true,
        healthStatus: "degraded",
        lastFetchedCount: 30,
        lastInsertedCount: 12,
        lastRunFinishedTime: "2026-07-08T08:00:00",
        platformKey: "hn",
        platformName: "Hacker News",
        qualityLevel: "warning",
        qualityScore: 70,
        status: "degraded",
      },
    ];

    const cards = buildHotspotPlatformCards(channels);

    expect(cards).toHaveLength(2);
    expect(cards[0]).toMatchObject({
      platformKey: "bbc",
      platformName: "BBC",
      channelCount: 2,
      enabledCount: 1,
      requiresAuthCount: 1,
      collectableCount: 1,
      openRiskCount: 1,
      highestRiskLevel: "high",
      healthStatus: "failed",
      qualityLevel: "risk",
      qualityScore: 66,
      lastRunFinishedTime: "2026-07-08T10:00:00",
      fetchedCount: 18,
      insertedCount: 5,
      updatedCount: 8,
    });
    expect(cards[1]).toMatchObject({
      platformKey: "hn",
      openRiskCount: 0,
      healthStatus: "degraded",
      qualityLevel: "warning",
      qualityScore: 70,
    });
  });
});
