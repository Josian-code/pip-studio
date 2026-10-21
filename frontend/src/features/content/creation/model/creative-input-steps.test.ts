import { describe, expect, it } from "vitest";
import type { CreativeBriefInput } from "../api/creative-brief.api";
import { creativeInputStepIssue, creativeSpecificationIssue } from "./creative-input-steps";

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
    expect(creativeInputStepIssue({ ...base, creationMode: "social", accountId: "12", contentType: "video" }, 3))
      .toContain("内容形式");
  });

  it("uses an account profile without requiring a publishing scene", () => {
    expect(creativeInputStepIssue({ ...base, creationMode: "social", accountId: "12",
      contentType: "article", intent: "想法" }, 3)).toBe("");
    expect(creativeInputStepIssue({ ...base, creationMode: "social", accountId: "12",
      contentType: "image", sceneKey: null, requirements: { imageCount: 3 } }, 3)).toBe("");
  });

  it("keeps social creation methods and their inputs in the same visible step", () => {
    const social = { ...base, creationMode: "social" as const, accountId: "12", contentType: null };
    expect(creativeInputStepIssue({ ...social, creationMethod: null }, 1)).toContain("创作方式");
    expect(creativeInputStepIssue({ ...social, creationMethod: "independent", intent: "" }, 1))
      .toContain("想创作什么");
    expect(creativeInputStepIssue({ ...social, creationMethod: "independent", intent: "想法" }, 1)).toBe("");
    expect(creativeInputStepIssue({ ...social, creationMethod: "replica" }, 1)).toContain("链接");
    expect(creativeInputStepIssue({ ...social, creationMethod: "material" }, 1)).toContain("资料");
    expect(creativeInputStepIssue({ ...social, creationMethod: "inspiration" }, 1)).toContain("灵感");
  });

  it("follows the four distinct source methods without restricting inspiration media", () => {
    expect(creativeInputStepIssue({ ...base }, 1)).toBe("");
    expect(creativeInputStepIssue({ ...base, intent: "想法" }, 2)).toBe("");
    expect(creativeInputStepIssue({ ...base, creationMethod: "replica", intent: "想法" }, 2)).toContain("链接");
    expect(creativeInputStepIssue({ ...base, creationMethod: "replica",
      sources: [{ kind: "link", url: "https://example.com" }] }, 2)).toBe("");
    expect(creativeInputStepIssue({ ...base, creationMethod: "material" }, 2)).toContain("资料");
    expect(creativeInputStepIssue({ ...base, creationMethod: "material",
      sources: [{ kind: "material", materialStorageKey: "source", role: "requiredFact" }] }, 2)).toBe("");
    expect(creativeInputStepIssue({ ...base, creationMethod: "inspiration",
      contentType: "image", sources: [{ kind: "inspiration", hotspotItemId: "13" }] }, 2)).toBe("");
  });

  it("leaves optional requirements optional", () => {
    expect(creativeInputStepIssue(base, 3)).toBe("");
  });

  it("keeps a custom quantity of three valid and reports the visible out-of-range input", () => {
    expect(creativeSpecificationIssue({ ...base, contentType: "image", requirements: { imageCount: 3 } })).toBe("");
    expect(creativeSpecificationIssue({ ...base, contentType: "image", requirements: { imageCount: 21 } })).toContain("1 至 20");
    expect(creativeInputStepIssue({ ...base, requirements: { paragraphCount: 501 } }, 3)).toContain("段落数量");
    expect(creativeSpecificationIssue({ ...base, requirements: { targetWords: null, paragraphCount: null } })).toBe("");
  });
});
