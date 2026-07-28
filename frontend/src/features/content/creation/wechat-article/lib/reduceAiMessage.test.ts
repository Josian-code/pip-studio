import { describe, expect, it } from "vitest";

import { reduceAiUpdateMessage } from "./reduceAiMessage";

describe("reduceAiMessage", () => {
  it("keeps custom and default no-rewrite messages", () => {
    expect(reduceAiUpdateMessage({ draftReview: { noRewriteNeeded: true, message: "已经足够自然。" } })).toBe(
      "已经足够自然。"
    );
    expect(reduceAiUpdateMessage({ review: { noRewriteNeeded: true } })).toBe(
      "深度检测结果认为当前正文无需修订，内容保持不变。"
    );
  });

  it("builds standard rewrite messages with tier label and rewritten count", () => {
    expect(
      reduceAiUpdateMessage({
        review: {
          standardRewrite: { rewrittenCount: 2, totalCount: 5 },
          reduceAiTierLabel: "深度",
        },
      })
    ).toBe("深度修已完成，正文已回填编辑器；已改 2/5 个块，AI 味评分正在后台深度刷新。");
  });

  it("keeps standard rewrite fallback label and omits invalid counts", () => {
    expect(reduceAiUpdateMessage({ review: { standardRewrite: { rewrittenCount: 0, totalCount: 5 } } })).toBe(
      "修订修已完成，正文已回填编辑器；AI 味评分正在后台深度刷新。"
    );
  });

  it("builds partial rewrite messages from detail or fast rewrite fallback", () => {
    expect(
      reduceAiUpdateMessage({
        review: {
          partialRewrite: true,
          partialRewriteDetail: { rewrittenCount: 3, totalCount: 8 },
          fastRewrite: { rewrittenCount: 1, totalCount: 2 },
        },
      })
    ).toBe("降低 AI 味道已完成，正文已回填编辑器；已改 3/8 个块，部分块保留原文，AI 味评分正在后台刷新。");

    expect(
      reduceAiUpdateMessage({
        review: {
          partialRewrite: true,
          fastRewrite: { rewrittenCount: 1, totalCount: 2 },
        },
      })
    ).toBe("降低 AI 味道已完成，正文已回填编辑器；已改 1/2 个块，部分块保留原文，AI 味评分正在后台刷新。");
  });

  it("keeps weak rewrite, percent, and default messages", () => {
    expect(reduceAiUpdateMessage({ review: { weakRewrite: true } })).toBe(
      "降低 AI 味道已完成，正文已回填编辑器；本轮改动偏轻，AI 味评分正在后台深度刷新。"
    );
    expect(reduceAiUpdateMessage({ review: { changeRatio: 0.126 } })).toBe(
      "降低 AI 味道已完成，正文已回填编辑器，改动约 13%，AI 味评分正在后台深度刷新。"
    );
    expect(reduceAiUpdateMessage(null)).toBe("降低 AI 味道已完成，正文已回填编辑器，AI 味评分正在后台深度刷新。");
  });
});
