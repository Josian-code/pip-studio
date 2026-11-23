import { describe, expect, it } from "vitest";

import {
  contentPlanComponentLabel,
  contentPlanComponentPositionLabel,
  contentPlanElementLabel,
  contentPlanImagePositionLabel,
  contentPlanLeadText,
  contentPlanSectionHeading,
  contentPlanSectionNumber,
  normalizeContentPlan,
  normalizeContentPlanComponentPlan,
  normalizeContentPlanComponentType,
  normalizeContentPlanVisualPlan,
  streamStatusLabel,
} from "./contentPlan";

describe("contentPlan", () => {
  it("retains actual research sources and filters unsafe links", () => {
    const source = { title: "公开资料", url: "https://example.org/source" };
    const plan = normalizeContentPlan({ core_thesis: "主题", webSearch: { completed: true, sources: [source,
      { title: "脚本", url: "javascript:alert(1)" }, { title: "凭据", url: "https://secret@example.org/" }] } });
    expect(plan?.["webSearch"]).toEqual({ completed: true, sources: [source] });
    expect(normalizeContentPlan({ core_thesis: "主题", webSearch: { completed: false, sources: [source] } })?.["webSearch"])
      .toEqual({ completed: false, sources: [] });
  });
  it("normalizes content plan strategy, sections, summary points and nested plans", () => {
    expect(
      normalizeContentPlan({
        core_thesis: " 核心判断 ",
        lead_angle: "",
        opening_section: { goal: " 开头目标 " },
        summary_points: [" 重点一 ", "", null, "重点二"],
        sections: [
          {
            section_id: " s1 ",
            plan_section_index: "2",
            heading: " 第一节 ",
            goal: " 说明变化 ",
            evidence_anchor: " 数据 ",
            suggested_element: "",
            slot_reason: " 承接开头 ",
          },
          {
            heading: "",
            goal: "",
          },
        ],
        visual_plan: {
          images: [{ id: "hero", image_prompt: " 配图提示 ", width: 83, insert_after_section_index: 1 }],
        },
        component_plan: {
          components: [{ id: "table1", semantic_type: "comparison-table", reason: "对比", section_index: 2 }],
        },
      })
    ).toMatchObject({
      coreThesis: "核心判断",
      leadAngle: "开头目标",
      summaryPoints: ["重点一", "重点二"],
      sections: [
        {
          planSectionId: "s1",
          planSectionIndex: 2,
          heading: "第一节",
          goal: "说明变化",
          evidenceAnchor: "数据",
          suggestedElement: "paragraph",
          slotReason: "承接开头",
        },
      ],
      visualPlan: {
        enabled: true,
        count: 1,
        images: [
          {
            imageId: "hero",
            prompt: "配图提示",
            widthPercent: 85,
            sectionIndex: 1,
            paragraphIndex: 0,
          },
        ],
      },
      componentPlan: {
        enabled: true,
        count: 1,
        items: [
          {
            componentId: "table1",
            componentType: "table",
            contentGoal: "对比",
            sectionIndex: 2,
          },
        ],
      },
    });
  });

  it("returns null for empty content plans", () => {
    expect(normalizeContentPlan(null)).toBeNull();
    expect(normalizeContentPlan({ sections: [{ heading: "", goal: "" }], summary_points: [" "] })).toBeNull();
  });

  it("decodes escaped planning text and suppresses duplicated generated excerpts", () => {
    expect(
      normalizeContentPlan({
        core_thesis: "ChatGPT 将迎史上最大改版，从单一聊天变身&ldquo;超级应用&rdquo;",
        sections: [
          {
            heading: "每赚1美元亏1.22美元，光鲜账本背后的血...",
            goal: "从表面上看，OpenAI 依然维持着行业领头羊的恐怖吸金能力...",
            evidence_anchor: "从表面上看，OpenAI 依然维持着行业领头羊的恐怖吸金能力。在今年一季度的财务表现中...",
          },
        ],
      })
    ).toMatchObject({
      coreThesis: "ChatGPT 将迎史上最大改版，从单一聊天变身“超级应用”",
      sections: [
        {
          goal: "从表面上看，OpenAI 依然维持着行业领头羊的恐怖吸金能力...",
          evidenceAnchor: "",
        },
      ],
    });
  });

  it("keeps lead text fallback order", () => {
    expect(
      contentPlanLeadText({
        opening_section: { goal: "开头目标" },
        editor_brief: { opening_move: "编辑 brief" },
      })
    ).toBe("开头目标");
    expect(contentPlanLeadText({ editor_brief: { opening_move: { title: "标题对象" } } })).toBe("标题对象");
  });

  it("normalizes visual and component plans from existing fallback fields", () => {
    expect(
      normalizeContentPlanVisualPlan({
        editor_brief: {
          visual_contract: {
            visual_plan: {
              reason: "需要图",
              images: [
                {
                  generation_prompt: "生成图",
                  display_width_percent: 12,
                  anchor_id: "sec-1",
                  after_paragraph_index: 3,
                },
              ],
            },
          },
        },
      })
    ).toEqual({
      enabled: true,
      count: 1,
      decisionReason: "需要图",
      skipReason: "",
      images: [
        {
          imageId: "img_1",
          prompt: "生成图",
          widthPercent: 20,
          planSectionId: "sec-1",
          sectionHeading: "",
          sectionAnchor: "",
          sectionIndex: 0,
          paragraphIndex: 3,
        },
      ],
    });

    expect(
      normalizeContentPlanComponentPlan({
        editor_brief: {
          component_plan: {
            skip_reason: "不需要组件",
          },
        },
      })
    ).toEqual({
      enabled: false,
      count: 0,
      decisionReason: "",
      skipReason: "不需要组件",
      items: [],
    });
  });

  it("keeps content plan labels and position copy unchanged", () => {
    expect(contentPlanImagePositionLabel({ sectionIndex: 2, paragraphIndex: 4 })).toBe("第 2 节 · 第 4 段后");
    expect(contentPlanImagePositionLabel({})).toBe("规划位置 · 合适段落后");
    expect(contentPlanComponentPositionLabel({ sectionIndex: 3, paragraphIndex: 1 })).toBe("第 3 节 · 第 1 段后");
    expect(contentPlanComponentPositionLabel({})).toBe("规划位置 · 合适段落后");

    expect(normalizeContentPlanComponentType("comparison-table")).toBe("table");
    expect(normalizeContentPlanComponentType("要点卡片")).toBe("cards");
    expect(normalizeContentPlanComponentType("key-point quote")).toBe("key_judgment");
    expect(normalizeContentPlanComponentType("paragraph")).toBe("");
    expect(contentPlanComponentLabel("table")).toBe("对比表");
    expect(contentPlanComponentLabel("unknown")).toBe("结构组件");
    expect(contentPlanElementLabel("blockquote")).toBe("关键判断");
    expect(contentPlanElementLabel("unknown")).toBe("自然段");
  });

  it("keeps section and stream status labels unchanged", () => {
    expect(contentPlanSectionNumber(0)).toBe("01");
    expect(contentPlanSectionNumber(8)).toBe("09");
    expect(contentPlanSectionHeading({ heading: "自定义标题" }, 0)).toBe("自定义标题");
    expect(contentPlanSectionHeading({ planSectionIndex: 4 }, 0)).toBe("第 4 节");
    expect(contentPlanSectionHeading({}, 1)).toBe("第 2 节");

    expect(streamStatusLabel("queued")).toBe("准备中");
    expect(streamStatusLabel("running")).toBe("执行中");
    expect(streamStatusLabel("completed")).toBe("已完成");
    expect(streamStatusLabel("failed")).toBe("失败");
    expect(streamStatusLabel("canceled")).toBe("已取消");
    expect(streamStatusLabel("draft")).toBe("草稿");
    expect(streamStatusLabel("generating")).toBe("生成中");
    expect(streamStatusLabel("ready")).toBe("待确认");
    expect(streamStatusLabel("ready_to_publish")).toBe("待发送到草稿箱");
    expect(streamStatusLabel("published")).toBe("历史发送（待核对）");
    expect(streamStatusLabel("custom")).toBe("custom");
    expect(streamStatusLabel("")).toBe("准备中");
  });
});
