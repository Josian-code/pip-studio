import { describe, expect, it } from "vitest";

import { ideaCreatePath } from "./dashboardDisplay";

describe("dashboardDisplay", () => {
  it("opens a reviewed hotspot in the unified creation flow", () => {
    const path = ideaCreatePath({
      displayTitle: "热点标题",
      id: "73",
    });

    expect(path).toBe(
      "/creation?launchMode=general&launchMethod=inspiration&launchContentType=article&launchHotspotItemId=73"
    );
    expect(path).not.toContain("/articles/new");
  });

  it("does not claim an invalid hotspot identity is selected", () => {
    expect(ideaCreatePath({ id: "hotspot-1" }))
      .toBe("/creation?launchMode=general&launchMethod=inspiration&launchContentType=article");
  });
});
