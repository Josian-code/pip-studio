import { describe, expect, it } from "vitest";
import { accountContentDefaults, contentDefaultSource, effectiveContentDefaults } from "./contentDefaults";
import type { AccountProfileSnapshot } from "../api";

function snapshot(overrides: Partial<AccountProfileSnapshot> = {}): AccountProfileSnapshot {
  return { workspaceId: "1", accountId: "7", identityVersion: 1, profileVersion: 1, schemaVersion: 3, source: "userConfirmed",
    profile: { positioning: "", domain: "", topics: [], audience: "", languageTag: "", writingPersona: "", writingStyle: "", visualStyle: "",
      constraints: { tone: "", notes: "", avoidTerms: [], mustPreserve: [] }, contentDefaults: { image: { imageCount: 5 }, video: { subtitles: false } } },
    platformContentDefaults: { image: { canvas: { mode: "ratio", ratioWidth: 16, ratioHeight: 9 }, imageCount: 3 }, video: { subtitles: true, frameRate: 30 } },
    ...overrides };
}

describe("account creation defaults inheritance", () => {
  it("keeps account overrides separate while resolving each actual suggested field", () => {
    const value = snapshot();
    expect(accountContentDefaults(value)).toEqual({ image: { imageCount: 5 }, video: { subtitles: false } });
    expect(effectiveContentDefaults(value)).toEqual({
      image: { canvas: { mode: "ratio", ratioWidth: 16, ratioHeight: 9 }, imageCount: 5 }, video: { subtitles: false, frameRate: 30 },
    });
    expect(contentDefaultSource(value, "image", "canvas")).toBe("platform");
    expect(contentDefaultSource(value, "image", "imageCount")).toBe("account");
    expect(contentDefaultSource(value, "video", "subtitles")).toBe("account");
    expect(contentDefaultSource(value, "article", "targetWords")).toBeNull();
  });
  it("replaces the whole canvas without inheriting the other mode or missing side", () => {
    const value = snapshot();
    value.profile.contentDefaults = { image: { canvas: { mode: "pixels", widthPx: 1280, heightPx: 720 } } };
    expect(effectiveContentDefaults(value).image).toEqual({ canvas: { mode: "pixels", widthPx: 1280, heightPx: 720 }, imageCount: 3 });
    value.profile.contentDefaults.image!.canvas = { mode: "ratio", ratioWidth: 4 };
    expect(effectiveContentDefaults(value).image?.canvas).toEqual({ mode: "ratio", ratioWidth: 4 });
  });
  it("restores only removed overrides and does not modify the platform snapshot", () => {
    const value = snapshot();
    const before = JSON.stringify(value.platformContentDefaults);
    value.profile.contentDefaults = { video: { subtitles: false } };
    expect(effectiveContentDefaults(value).image?.imageCount).toBe(3);
    expect(contentDefaultSource(value, "image", "imageCount")).toBe("platform");
    expect(JSON.stringify(value.platformContentDefaults)).toBe(before);
  });
});
