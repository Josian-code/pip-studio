import { describe, expect, it } from "vitest";

import { ideaCreatePath } from "./dashboardDisplay";

describe("dashboardDisplay", () => {
  it("builds creator route query with lower camel case fields", () => {
    const path = ideaCreatePath({
      displayTitle: "热点标题",
      id: "hotspot-1",
    });

    expect(path).toBe(
      "/articles/new?sourceType=hotspot&hotspotId=hotspot-1&hotspot=%E7%83%AD%E7%82%B9%E6%A0%87%E9%A2%98"
    );
    expect(path).not.toContain("source_type");
    expect(path).not.toContain("hotspot_id");
  });
});
