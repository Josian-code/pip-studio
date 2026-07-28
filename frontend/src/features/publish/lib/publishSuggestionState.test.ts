import { describe, expect, it } from "vitest";

import {
  applyPublishSuggestionsState,
  applyTitleCandidatesState,
  normalizePublishSummary,
  normalizePublishTitleCandidates,
} from "./publishSuggestionState";

describe("publishSuggestionState", () => {
  it("normalizes title candidates and summary without inventing fields", () => {
    expect(normalizePublishTitleCandidates(["标题 A"])).toEqual(["标题 A"]);
    expect(normalizePublishTitleCandidates("标题 A")).toEqual([]);
    expect(normalizePublishSummary("  摘要  ")).toBe("摘要");
  });

  it("applies automatic suggestions only when the user has not changed the draft", () => {
    expect(
      applyPublishSuggestionsState({
        result: { titleCandidates: ["标题 A"], summary: "摘要 A" },
        manual: false,
        currentTitle: "旧标题",
        currentSummary: "旧摘要",
        titleBeforeRequest: "旧标题",
        summaryBeforeRequest: "旧摘要",
      })
    ).toEqual({
      nextSummary: "摘要 A",
      nextTitle: "标题 A",
      shouldApplySummary: true,
      shouldApplyTitle: true,
      titleCandidates: ["标题 A"],
    });
  });

  it("does not overwrite user edits from a stale automatic response", () => {
    expect(
      applyPublishSuggestionsState({
        result: { titleCandidates: ["标题 A"], summary: "摘要 A" },
        manual: false,
        currentTitle: "用户改过的标题",
        currentSummary: "用户改过的摘要",
        titleBeforeRequest: "旧标题",
        summaryBeforeRequest: "旧摘要",
      })
    ).toEqual({
      nextSummary: "",
      nextTitle: "",
      shouldApplySummary: false,
      shouldApplyTitle: false,
      titleCandidates: ["标题 A"],
    });
  });

  it("manual suggestions always use the first candidate and returned summary", () => {
    expect(
      applyPublishSuggestionsState({
        result: { titleCandidates: ["标题 A"], summary: "摘要 A" },
        manual: true,
        currentTitle: "用户改过的标题",
        currentSummary: "用户改过的摘要",
        titleBeforeRequest: "旧标题",
        summaryBeforeRequest: "旧摘要",
      })
    ).toMatchObject({
      nextSummary: "摘要 A",
      nextTitle: "标题 A",
      shouldApplySummary: true,
      shouldApplyTitle: true,
    });
  });

  it("applies title candidates to the form only for manual title refreshes", () => {
    expect(applyTitleCandidatesState({ result: { titleCandidates: ["标题 A"] }, manual: false })).toEqual({
      nextTitle: "",
      shouldApplyTitle: false,
      titleCandidates: ["标题 A"],
    });
    expect(applyTitleCandidatesState({ result: { titleCandidates: ["标题 A"] }, manual: true })).toEqual({
      nextTitle: "标题 A",
      shouldApplyTitle: true,
      titleCandidates: ["标题 A"],
    });
  });
});
