import { describe, expect, it } from "vitest";
import type { PublishRecommendationScan } from "../api/publish-capability.api";
import { recommendationNotice } from "./recommendationNotice";

const complete: PublishRecommendationScan = {
  candidateLimit: 100, capabilityCheckLimit: 24, platformLimit: 10,
  scenePageSize: 50, scenePageLimit: 4, checkedAccounts: 1, checkedScenes: 1,
  candidateTruncated: false, capabilityTruncated: false, platformTruncated: false,
  sceneTruncated: false, snapshotChanged: false, evaluatedAt: "2026-09-27T00:00:00Z",
};

describe("recommendation coverage notice", () => {
  it.each(["candidateTruncated", "capabilityTruncated", "platformTruncated", "sceneTruncated", "snapshotChanged"] as const)(
    "reports incomplete scanning for %s even with no records", (flag) => {
      const partial = { ...complete, [flag]: true };
      expect(recommendationNotice(0, partial)).toContain("尚未完成检查");
      expect(recommendationNotice(1, partial)).toContain("部分账号");
    },
  );
  it("never infers all platforms unsupported from a complete candidate scan", () => {
    expect(recommendationNotice(0, complete)).toContain("本次候选");
    expect(recommendationNotice(1, complete)).toBe("");
    expect(recommendationNotice(0, null)).toBe("");
  });
});
