import { describe, expect, it } from "vitest";

import {
  applyQualityPayloadToStream,
  hasStoredQualityScore,
  streamContentWordCount,
  streamQualityCaption,
  streamQualityHasDistribution,
  streamQualityPercent,
  streamScoreKicker,
  streamScoreTone,
} from "./streamQuality";

describe("streamQuality", () => {
  it("applies quality payload fields to stream state", () => {
    const stream = { status: "draft" };
    applyQualityPayloadToStream(
      stream,
      {
        label: "AI 味评分",
        scoreSource: "",
        detectionSource: "rule",
        compositeScore: 31,
        sections: [{ id: 1 }],
        paragraphs: [{ id: 2 }],
        distribution: { human: 1 },
        humanizer: { summary: "建议" },
        llmDetection: { diagnosisSource: "llm_primary", mode: " Deep " },
      },
      { status: "saved" }
    );

    expect(stream).toEqual({
      status: "saved",
      qualityLabel: "AI 味评分",
      qualitySource: "rule",
      qualityMode: "deep",
      compositeScore: 31,
      qualitySections: [{ id: 1 }],
      qualityParagraphs: [{ id: 2 }],
      qualityDistribution: { human: 1 },
      qualityHumanizer: { summary: "建议" },
    });
  });

  it("detects stored quality scores and score display state", () => {
    expect(hasStoredQualityScore(0)).toBe(true);
    expect(hasStoredQualityScore("  ")).toBe(false);
    expect(hasStoredQualityScore("bad")).toBe(false);

    expect(streamScoreTone(false, 10)).toBe("default");
    expect(streamScoreTone(true, 24)).toBe("excellent");
    expect(streamScoreTone(true, 32)).toBe("good");
    expect(streamScoreTone(true, 33)).toBe("warning");

    expect(streamQualityPercent(false, 50)).toBe(0);
    expect(streamQualityPercent(true, -5)).toBe(0);
    expect(streamQualityPercent(true, 120)).toBe(100);
    expect(streamQualityPercent(true, 27)).toBe(27);
  });

  it("detects non-empty quality distribution only when score exists", () => {
    expect(streamQualityHasDistribution(false, { human: 1 })).toBe(false);
    expect(streamQualityHasDistribution(true, { human: 0, suspect: 0, ai: 0 })).toBe(false);
    expect(streamQualityHasDistribution(true, { human: 0, suspect: 2, ai: 0 })).toBe(true);
  });

  it("counts stream content words after markdown and html cleanup", () => {
    expect(streamContentWordCount("# 标题\n- 要点\n[链接文本](https://example.com)\n`代码`\n<p>正文</p>")).toBe(
      "标题要点链接文本代码正文".length
    );
    expect(streamContentWordCount("```js\nconst a = 1\n```\n正文")).toBe("正文".length);
  });

  it("keeps quality caption copy unchanged", () => {
    expect(streamQualityCaption({ postReduceRefreshing: true })).toBe(
      "降低后的 AI 味评分正在后台刷新，改写结果已经先返回。"
    );
    expect(streamQualityCaption({ stale: true })).toBe(
      "正文已经改动，旧评分不再代表当前内容。点一下检测，系统会先保存当前版本，再刷新这一轮 AI 味诊断。"
    );
    expect(streamQualityCaption({ failed: true, markdown: "" })).toBe("这轮写作已经停止，所以还没有可检测的正文。");
    expect(streamQualityCaption({ markdown: "" })).toBe("先把正文准备出来。");
    expect(streamQualityCaption({ markdown: "正文" })).toBe("");
    expect(streamQualityCaption({ hasScore: true, usesLlm: true, humanizer: { summary: "自定义建议" } })).toBe(
      "自定义建议"
    );
    expect(streamQualityCaption({ hasScore: true, usesLlm: true })).toBe(
      "大模型已完成主观 AI 味识别，并生成修改指导书。"
    );
    expect(streamQualityCaption({ hasScore: true, score: 24 })).toBe(
      "这版已经比较像真人编辑写法，可以直接去微调标题和关键段落。"
    );
    expect(streamQualityCaption({ hasScore: true, score: 32 })).toBe(
      "整体可用，但还有一点模型直出的痕迹，建议再润一轮开头和转折。"
    );
    expect(streamQualityCaption({ hasScore: true, score: 33 })).toBe(
      "这一版 AI 味偏重，建议补更多真实判断、案例和个性表达。"
    );
  });

  it("keeps score kicker copy unchanged", () => {
    expect(streamScoreKicker(false, false)).toBe("");
    expect(streamScoreKicker(true, true)).toBe("大模型主观识别结果");
    expect(streamScoreKicker(true, false)).toBe("这份评分主要帮你快速定位“哪里像模型直出”");
  });
});
