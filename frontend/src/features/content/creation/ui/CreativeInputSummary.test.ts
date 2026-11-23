// @vitest-environment jsdom
import { createApp } from "vue";
import { afterEach, describe, expect, it } from "vitest";
import type { CreativeBriefPreview, NormalizedCreativeRequirements } from "../api/creative-brief.api";
import type { CreativeBriefPreparation } from "../api/creative-brief-version.api";
import CreativeInputSummary from "./CreativeInputSummary.vue";

const effective: NormalizedCreativeRequirements = {
  positioning: "分享生活经验", domain: "生活", topics: ["退休生活"], audience: "同龄人", tone: "",
  languageTag: "zh-CN", writingPersona: "朋友", writingStyle: "故事叙述", visualStyle: "暖色",
  notes: "", avoidTerms: [], mustPreserve: ["事实声明"], widthPx: null, heightPx: null,
  imageCount: null, targetWords: null, paragraphCount: null, requestTranscript: null,
};
function preview(contentType: "article" | "image" = "article"): CreativeBriefPreview {
  return {
    input: { entry: "creation", creationMode: "social", creationMethod: "independent", contentType,
      presentationSubtype: null, accountId: "12", sceneKey: null, intent: "分享退休后学画画的经历",
      requirements: effective, sources: [], factDecisions: [] },
    accountProfile: null,
    requirements: { effective, origins: [{ field: "tone", origin: "user", protectedValue: false },
      { field: "mustPreserve", origin: "account", protectedValue: true }], issues: [],
      contentDefaults: { article: { targetWords: 1200, paragraphCount: 6 },
        image: { imageCount: 3, canvas: { mode: "ratio", ratioWidth: 3, ratioHeight: 4 } } },
      mediaPreferences: { text: { structure: "开场、经历、收获" }, image: { style: "水彩", composition: "留白" } } },
    issues: [], inputComplete: true, generationReady: false,
  };
}
let app: ReturnType<typeof createApp>;
let host: HTMLDivElement;
function render(value: CreativeBriefPreview | CreativeBriefPreparation) {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(CreativeInputSummary, { value, accountName: "学画日记", platformKey: "wechat_mp" });
  app.mount(host);
  return host.textContent ?? "";
}
afterEach(() => { app?.unmount(); host?.remove(); });
describe("saved creation condition review", () => {
  it("separates prose requirements from effective tail options and hides disabled copy", () => {
    const value = preview();
    value.requirements = { ...value.requirements, effective: { ...effective,
      notes: "用短句\n文末关注提示：开启\n关注提示文案：关注获取更新\n文末风险提示：关闭\n风险提示文案：隐藏的提示" } };
    const text = render(value);
    expect(text).toContain("正文要求用短句");
    expect(text).toContain("关注提示关注获取更新");
    expect(text).toContain("风险提示不显示");
    expect(text).not.toContain("隐藏的提示");
    expect(text).not.toContain("文末关注提示：");
  });
  it("reviews saved effective factors without inventing a model or quote", () => {
    const text = render(preview());
    expect(text).toContain("学画日记");
    expect(text).toContain("公众号");
    expect(text).toContain("本次不采用");
    expect(text).toContain("账号默认 · 必须保留");
    expect(text).toContain("1200");
    expect(text).toContain("开场、经历、收获");
    expect(text).not.toContain("本次最高额度");
    expect(text).not.toContain("生产模型与额度");
  });
  it("shows inherited image count and ratio without claiming a generated size", () => {
    const text = render(preview("image"));
    expect(text).toContain("贴图号");
    expect(text).toContain("3 张");
    expect(text).toContain("3:4，生成前核对可用尺寸");
    expect(text).toContain("水彩");
    expect(text).toContain("留白");
    expect(text).not.toContain("文章结构");
  });
  it("keeps the real frozen production quote visible when preparing AI generation", () => {
    const value: CreativeBriefPreparation = { ...preview(), schemaVersion: 3, workspaceId: "11", briefId: "31",
      briefHeadVersion: "2", source: null, platform: null, textSteps: [], imageSteps: [],
      maximumQuotaUnits: "10.00", inputHash: "frozen-input", generationReady: false };
    const text = render(value);
    expect(text).toContain("本次最高额度10.00 额度");
    expect(text).toContain("使用的模型");
  });
});
