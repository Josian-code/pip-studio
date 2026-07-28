import { describe, expect, it } from "vitest";

import {
  appendHotspotExpansionCreationFormData,
  applyHotspotExpansionCreationContext,
  normalizeHotspotExpansionCreationContext,
} from "./hotspotExpansionCreationContext";

describe("hotspotExpansionCreationContext", () => {
  it("normalizes route query into hidden article creation context", () => {
    const context = normalizeHotspotExpansionCreationContext({
      sourceType: "hotspot_expansion",
      hotspotId: "legacy-hotspot",
      hotspotItemId: "hotspot-1",
      title: "AI 搜索产品为什么突然升温",
      contentForm: "深度图文",
      outline: '["先讲事件", "再讲产业变化"]',
      coreViewpoint: "搜索入口正在从关键词转向任务结果。",
      referenceLinks: "https://example.com/a\nhttps://example.com/b",
      riskTips: "避免把产品发布写成确定性投资建议",
      targetAccountId: "account-1",
      targetPlatformKey: "wechat",
    });

    expect(context).toEqual({
      sourceType: "hotspot_expansion",
      hotspotId: "hotspot-1",
      title: "AI 搜索产品为什么突然升温",
      contentForm: "深度图文",
      outline: '["先讲事件", "再讲产业变化"]',
      coreViewpoint: "搜索入口正在从关键词转向任务结果。",
      referenceLinks: "https://example.com/a\nhttps://example.com/b",
      riskTips: "避免把产品发布写成确定性投资建议",
      targetAccountId: "account-1",
      targetPlatformKey: "wechat",
    });
  });

  it("applies expansion context to form state and appends generation fields", () => {
    const form = {
      sourceType: "hotspot",
      hotspotId: "",
      hotspotTitle: "",
      customTitle: "",
      contentForm: "",
      coreViewpoint: "",
      outline: "",
      referenceLinks: "",
      riskTips: "",
      targetAccountId: "",
      targetPlatformKey: "",
    };
    const context = normalizeHotspotExpansionCreationContext({
      sourceType: "hotspot_expansion",
      hotspotItemId: "hotspot-1",
      title: "可创作选题",
      outline: "第一段\n第二段",
      coreViewpoint: "核心判断",
      referenceLinks: "https://example.com/a",
      riskTips: "注意表达边界",
      contentForm: "长文",
      targetAccountId: "account-1",
      targetPlatformKey: "wechat",
    });

    applyHotspotExpansionCreationContext(form, context);

    expect(form).toMatchObject({
      sourceType: "hotspot_expansion",
      hotspotId: "hotspot-1",
      hotspotTitle: "可创作选题",
      customTitle: "可创作选题",
      coreViewpoint: "核心判断",
      outline: "第一段\n第二段",
      referenceLinks: "https://example.com/a",
      riskTips: "注意表达边界",
    });

    const formData = new FormData();
    appendHotspotExpansionCreationFormData(formData, form);

    expect(formData.get("hotspotItemId")).toBe("hotspot-1");
    expect(formData.has("hotspotTopicId")).toBe(false);
    expect(formData.has("expansionId")).toBe(false);
    expect(formData.has("expansionItemId")).toBe(false);
    expect(formData.get("contentForm")).toBe("长文");
    expect(formData.get("coreViewpoint")).toBe("核心判断");
    expect(formData.get("outline")).toBe("第一段\n第二段");
    expect(formData.get("referenceLinks")).toBe("https://example.com/a");
    expect(formData.get("riskTips")).toBe("注意表达边界");
    expect(formData.get("targetAccountId")).toBe("account-1");
    expect(formData.get("targetPlatformKey")).toBe("wechat");
  });
});
