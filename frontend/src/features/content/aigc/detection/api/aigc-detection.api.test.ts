import { describe, expect, it } from "vitest";

import { normalizeQualityPayload } from "./aigc-detection.api";

describe("aigc-detection.api", () => {
  it("normalizes mixed protocol quality response fields at explicit adapter boundaries", () => {
    expect(
      normalizeQualityPayload({
        composite_score: 27,
        detection_source: "rule",
        score_source: "llm_primary",
        llm_detection: {
          diagnosis_source: "llm_primary",
          mode: " Deep ",
        },
        rewrite_report: {
          detection_mode: "full",
          diagnosis_pipeline: {
            mode: "pipeline",
          },
        },
      })
    ).toMatchObject({
      compositeScore: 27,
      detectionSource: "rule",
      scoreSource: "llm_primary",
      llmDetection: {
        diagnosisSource: "llm_primary",
        mode: " Deep ",
      },
      rewriteReport: {
        detectionMode: "full",
        diagnosisPipeline: {
          mode: "pipeline",
        },
      },
    });
  });
});
