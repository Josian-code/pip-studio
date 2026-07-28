import { describe, expect, it } from "vitest";

import { normalizeTaskOutput, parseTaskJsonRecord } from "./taskOutput";

describe("task output normalization", () => {
  it("parses raw task output JSON records", () => {
    expect(parseTaskJsonRecord('{"partial_content":"hello"}')).toEqual({
      partial_content: "hello",
    });
    expect(parseTaskJsonRecord("not-json")).toEqual({});
  });

  it("normalizes job output fields to lower camel case for runtime usage", () => {
    const output = normalizeTaskOutput({
      agent_runtime: {
        next_action: "generate_draft",
        planner: "adaptive",
        quality_retry_reason: "score too high",
      },
      agent_trace: [
        {
          detail: "selected",
          next_action: "evaluate_quality",
          output_keys: ["partial_content", "draft_review"],
          tool: "planner",
        },
      ],
      draft_review: {
        auto_post_draft_reduce_ai: true,
        partial_rewrite_detail: {
          rewritten_count: 2,
        },
        summary: "需要降低 AI 味",
      },
      partial_content: "草稿正文",
      quality_loop: {
        attempts: 1,
        max_attempts: 2,
        retry_reason: "score too high",
      },
      stage: "evaluate_quality",
    });

    expect(output).toMatchObject({
      agentRuntime: {
        nextAction: "generate_draft",
        planner: "adaptive",
        qualityRetryReason: "score too high",
      },
      agentTrace: [
        {
          nextAction: "evaluate_quality",
          outputKeys: ["partial_content", "draft_review"],
          tool: "planner",
        },
      ],
      draftReview: {
        autoPostDraftReduceAi: true,
        partialRewriteDetail: {
          rewrittenCount: 2,
        },
        summary: "需要降低 AI 味",
      },
      partialContent: "草稿正文",
      qualityLoop: {
        attempts: 1,
        maxAttempts: 2,
        retryReason: "score too high",
      },
      stage: "evaluate_quality",
    });

    expect(output).not.toHaveProperty("agent_runtime");
    expect(output).not.toHaveProperty("agent_trace");
    expect(output.agentRuntime).not.toHaveProperty("next_action");
    expect(output.agentRuntime).not.toHaveProperty("quality_retry_reason");
    expect(output.agentTrace?.[0]).not.toHaveProperty("next_action");
    expect(output.agentTrace?.[0]).not.toHaveProperty("output_keys");
    expect(output.draftReview).not.toHaveProperty("auto_post_draft_reduce_ai");
    expect(output.draftReview?.["partialRewriteDetail"]).not.toHaveProperty("rewritten_count");
    expect(output.qualityLoop).not.toHaveProperty("max_attempts");
    expect(output.qualityLoop).not.toHaveProperty("retry_reason");
  });

  it("falls back agent runtime nextAction to stage when runtime is absent", () => {
    const output = normalizeTaskOutput({
      stage: "save_article",
    });

    expect(output.agentRuntime).toEqual({
      nextAction: "save_article",
    });
  });
});
