import { describe, expect, it } from "vitest";

import { buildPendingStickerPlan } from "./stickerCreator";
import { normalizePlan } from "./stickerPlan";
import type { StickerPlanPayload } from "../types";

describe("stickerPlan", () => {
  it("normalizes backend sticker plan fields to lower camel case", () => {
    const plan = normalizePlan({
      source_type: "hotspot",
      title: "热点贴图",
      title_candidates: ["标题 A"],
      text_prompt: "按运营口吻生成配文",
      communication_goal: "讲清楚核心变化",
      reader_takeaway: "读者知道下一步怎么做",
      used_model: true,
      images: [
        {
          id: "image-1",
          title: "第一张",
          content_goal: "解释背景",
          image_copy: "背景速览",
        },
      ],
    });

    expect(plan.sourceType).toBe("hotspot");
    expect(plan.titleCandidates?.[0]).toBe("标题 A");
    expect(plan.textPrompt).toBe("按运营口吻生成配文");
    expect(plan.communicationGoal).toBe("讲清楚核心变化");
    expect(plan.readerTakeaway).toBe("读者知道下一步怎么做");
    expect(plan.usedModel).toBe(true);
    expect(plan.images[0]).toMatchObject({
      contentGoal: "解释背景",
      imageCopy: "背景速览",
    });
    expect(plan).not.toHaveProperty("source_type");
    expect(plan.images[0]).not.toHaveProperty("content_goal");
  });

  it("builds pending plans with lower camel case fields", () => {
    const payload: StickerPlanPayload = {
      source_type: "title",
      image_title: "选题方向",
      ratio: "1280:1707",
      tags: ["运营"],
    };

    const plan = buildPendingStickerPlan(payload);

    expect(plan.sourceType).toBe("title");
    expect(plan.titleCandidates).toEqual(["选题方向"]);
    expect(plan.textPrompt).toBe("");
    expect(plan.communicationGoal).toContain("正在分析素材");
    expect(plan.usedModel).toBe(false);
    expect(plan).not.toHaveProperty("source_type");
    expect(plan).not.toHaveProperty("title_candidates");
  });
});
