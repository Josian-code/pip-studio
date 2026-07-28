import { describe, expect, it } from "vitest";
import type { RouteLocationNormalizedLoaded } from "vue-router";

import { settingsRouteLoadKey } from "./useSettingsRuntime";

function settingsRoute(query: Record<string, string>): Pick<RouteLocationNormalizedLoaded, "path" | "query"> {
  return {
    path: "/settings",
    query,
  };
}

describe("settingsRouteLoadKey", () => {
  it("does not reload settings data when only the model type changes", () => {
    expect(settingsRouteLoadKey(settingsRoute({ section: "models", modelType: "llm" }))).toBe(
      settingsRouteLoadKey(settingsRoute({ section: "models", modelType: "image" }))
    );
  });

  it("does not reload settings data for page-only query state", () => {
    expect(settingsRouteLoadKey(settingsRoute({ section: "accounts", platform: "all" }))).toBe(
      settingsRouteLoadKey(settingsRoute({ section: "models", configTab: "video" }))
    );
  });

  it.each([
    [{ section: "accounts" }, { section: "accounts", accountId: "12" }],
    [{ section: "accounts" }, { section: "accounts", mode: "new" }],
  ])("reloads settings data for backend query changes", (left, right) => {
    expect(settingsRouteLoadKey(settingsRoute(left))).not.toBe(
      settingsRouteLoadKey(settingsRoute(right))
    );
  });
});
