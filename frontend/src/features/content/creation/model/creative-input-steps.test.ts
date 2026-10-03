import { describe, expect, it } from "vitest";
import type { CreativeBriefInput } from "../api/creative-brief.api";
import { creativeInputStepIssue } from "./creative-input-steps";

const base: CreativeBriefInput = {
  entry: "creation", creationMode: "general", creationMethod: "independent",
  contentType: "article", accountId: null, sceneKey: null, intent: "", sources: [],
};

describe("guided creative input", () => {
  it("starts general creation without an account, while social needs an account", () => {
    expect(creativeInputStepIssue(base, 0)).toBe("");
    expect(creativeInputStepIssue({ ...base, creationMode: "social" }, 0)).toContain("账号");
    expect(creativeInputStepIssue({ ...base, creationMode: "social", accountId: "12" }, 0)).toBe("");
  });

  it("keeps unsupported output formats unavailable", () => {
    expect(creativeInputStepIssue({ ...base, contentType: "video" }, 0)).not.toBe("");
    expect(creativeInputStepIssue({ ...base, creationMode: "social", accountId: "12", contentType: "video" }, 0)).toBe("");
    expect(creativeInputStepIssue({ ...base, creationMode: "social", accountId: "12", contentType: "video" }, 1))
      .toContain("内容形式");
  });

  it("requires a real scene for social source progression", () => {
    expect(creativeInputStepIssue({ ...base, creationMode: "social", accountId: "12",
      contentType: "article", intent: "想法" }, 1)).toContain("场景");
  });

  it("follows the four distinct source methods without restricting inspiration media", () => {
    expect(creativeInputStepIssue({ ...base, intent: "想法" }, 1)).toBe("");
    expect(creativeInputStepIssue({ ...base, creationMethod: "replica", intent: "想法" }, 1)).toContain("链接");
    expect(creativeInputStepIssue({ ...base, creationMethod: "replica",
      sources: [{ kind: "link", url: "https://example.com" }] }, 1)).toBe("");
    expect(creativeInputStepIssue({ ...base, creationMethod: "material" }, 1)).toContain("资料");
    expect(creativeInputStepIssue({ ...base, creationMethod: "material",
      sources: [{ kind: "material", materialStorageKey: "source", role: "requiredFact" }] }, 1)).toBe("");
    expect(creativeInputStepIssue({ ...base, creationMethod: "inspiration",
      contentType: "image", sources: [{ kind: "inspiration", hotspotItemId: "13" }] }, 1)).toBe("");
  });

  it("leaves optional requirements optional", () => {
    expect(creativeInputStepIssue(base, 2)).toBe("");
  });
});
