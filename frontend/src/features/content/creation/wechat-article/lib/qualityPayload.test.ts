import { describe, expect, it } from "vitest";

import { qualityPayloadHasScore, qualityPayloadMode, qualityPayloadUsesLlm } from "./qualityPayload";

describe("qualityPayload", () => {
  it("detects finite composite scores and rejects empty values", () => {
    expect(qualityPayloadHasScore({ compositeScore: 0 })).toBe(true);
    expect(qualityPayloadHasScore({ compositeScore: "87.5" })).toBe(true);
    expect(qualityPayloadHasScore({ compositeScore: "" })).toBe(false);
    expect(qualityPayloadHasScore({ compositeScore: "   " })).toBe(false);
    expect(qualityPayloadHasScore({ compositeScore: "bad-score" })).toBe(false);
    expect(qualityPayloadHasScore({ compositeScore: null })).toBe(false);
    expect(qualityPayloadHasScore(null)).toBe(false);
  });

  it("detects llm primary quality sources", () => {
    expect(qualityPayloadUsesLlm({ scoreSource: "llm_primary" })).toBe(true);
    expect(qualityPayloadUsesLlm({ detectionSource: "llm_primary" })).toBe(true);
    expect(qualityPayloadUsesLlm({ llmDetection: { diagnosisSource: "llm_primary" } })).toBe(true);
    expect(qualityPayloadUsesLlm({ scoreSource: "heuristic" })).toBe(false);
    expect(qualityPayloadUsesLlm(null)).toBe(false);
  });

  it("normalizes quality detection mode by priority", () => {
    expect(
      qualityPayloadMode({
        rewriteReport: {
          detectionMode: " FULL ",
          diagnosisPipeline: { mode: "pipeline" },
        },
        llmDetection: { mode: "llm" },
      })
    ).toBe("full");
    expect(qualityPayloadMode({ rewriteReport: { diagnosisPipeline: { mode: " PIPELINE " } } })).toBe("pipeline");
    expect(qualityPayloadMode({ llmDetection: { mode: " LLM " } })).toBe("llm");
    expect(qualityPayloadMode()).toBe("");
  });
});
