import { describe, expect, it } from "vitest";

import { adminTrendBucketEnd, parseAdminTime } from "./labels";

describe("inspiration admin time labels", () => {
  it("treats backend LocalDateTime values as UTC", () => {
    expect(parseAdminTime("2026-08-04T03:28:26")?.toISOString()).toBe("2026-08-04T03:28:26.000Z");
  });

  it("preserves explicit offsets", () => {
    expect(parseAdminTime("2026-08-04T11:28:26+08:00")?.toISOString()).toBe("2026-08-04T03:28:26.000Z");
  });

  it("labels trend points by the end of their aggregation bucket", () => {
    expect(adminTrendBucketEnd("2026-08-04T01:28:26", "24h")?.toISOString()).toBe("2026-08-04T01:58:26.000Z");
    expect(adminTrendBucketEnd("2026-08-03T03:28:26", "7d")?.toISOString()).toBe("2026-08-03T09:28:26.000Z");
  });
});
