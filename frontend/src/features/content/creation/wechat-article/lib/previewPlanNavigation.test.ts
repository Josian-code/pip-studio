import { beforeEach, describe, expect, it } from "vitest";

import {
  findPreviewNodeForPlanSection,
  isPreviewIntroCandidateNode,
  nodePlanSectionId,
  normalizePlanLocatorText,
  normalizePlanSectionId,
  planLocatorChunks,
  planSectionLocatorParts,
  previewIntroParagraphNode,
  previewPlanCandidateNodes,
  scorePreviewNodeForPlanSection,
  visiblePreviewSectionHeadingNodes,
} from "./previewPlanNavigation";

function markRect(element: Element, width = 120, height = 24) {
  Object.defineProperty(element, "getBoundingClientRect", {
    configurable: true,
    value: () =>
      ({
        x: 0,
        y: 0,
        top: 0,
        left: 0,
        right: width,
        bottom: height,
        width,
        height,
        toJSON: () => ({}),
      }) as DOMRect,
  });
}

function visible(element: Element) {
  markRect(element);
  return element;
}

describe("previewPlanNavigation", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it("collects only visible content headings outside title/component/card blocks", () => {
    const root = document.createElement("main");
    root.innerHTML = `
      <h2 id="visible">章节标题</h2>
      <h3 id="title" data-preview-source-role="title">文章标题</h3>
      <h3 id="component" data-plan-anchor-role="component">组件标题</h3>
      <section data-plan-anchor-role="component"><h2 id="inside-component">组件内标题</h2></section>
      <section data-template-block="cards"><h3 id="inside-cards">卡片标题</h3></section>
      <h3 id="hidden">不可见标题</h3>
    `;
    Array.from(root.querySelectorAll("h2,h3")).forEach((node) => markRect(node));
    markRect(root.querySelector("#hidden") as Element, 0, 0);

    expect(visiblePreviewSectionHeadingNodes(root).map((node) => node.id)).toEqual(["visible"]);
    expect(visiblePreviewSectionHeadingNodes(null)).toEqual([]);
  });

  it("normalizes plan locator text and chunks with existing loose fallback semantics", () => {
    expect(normalizePlanLocatorText("第3节：《AI 增长》_路径!")).toBe("ai增长路径");
    expect(normalizePlanLocatorText("<strong>关键 判断</strong>")).toBe("关键判断");
    expect(normalizePlanLocatorText(0)).toBe("");
    expect(planLocatorChunks("自然段，AI 增长路径，AI 增长路径，AB，卡片组")).toEqual(["ai增长路径"]);
  });

  it("builds section locator parts and normalized section ids", () => {
    expect(
      planSectionLocatorParts({
        heading: "核心判断",
        goal: "说明增长路径",
        evidenceAnchor: "用户反馈",
        slotReason: "承接案例",
      })
    ).toEqual(["核心判断", "说明增长路径", "用户反馈", "承接案例"]);
    expect(planSectionLocatorParts({ planSectionIndex: 2 })).toEqual(["第 2 节"]);
    expect(planSectionLocatorParts({ plan_section_index: 2 })).toEqual(["第 2 节"]);
    expect(normalizePlanSectionId("  A/B 中文 42  ")).toBe("A_B_42");

    const parent = document.createElement("section");
    parent.setAttribute("data-plan-section-id", "sec 1");
    const child = document.createElement("p");
    parent.appendChild(child);

    expect(nodePlanSectionId(child)).toBe("sec_1");
    expect(nodePlanSectionId(null)).toBe("");
  });

  it("filters preview candidate nodes by image role, title role, visibility, text length, and duplicate key", () => {
    const root = document.createElement("main");
    root.innerHTML = `
      <p id="target">核心判断一</p>
      <p id="duplicate">核心判断一</p>
      <p id="short">短</p>
      <p id="title" data-preview-source-role="title">有效标题正文</p>
      <p id="image" data-image-id="img_1">图片节点正文</p>
      <p id="hidden">有效但不可见</p>
    `;
    Array.from(root.querySelectorAll("p")).forEach((node) => markRect(node));
    markRect(root.querySelector("#hidden") as Element, 0, 0);

    expect(previewPlanCandidateNodes(root).map((node) => node.id)).toEqual(["target"]);
    expect(previewPlanCandidateNodes(null)).toEqual([]);
  });

  it("scores preview nodes with heading, goal, chunks, heading tag, and template asset bonus", () => {
    const wrapper = document.createElement("section");
    wrapper.setAttribute("data-ww-source", "template-asset");
    const heading = document.createElement("h2");
    heading.textContent = "核心判断：产品增长路径";
    wrapper.appendChild(heading);

    expect(
      scorePreviewNodeForPlanSection(heading, {
        heading: "核心判断",
        goal: "产品增长路径",
        evidenceAnchor: "增长路径",
      })
    ).toBeGreaterThanOrEqual(234);
    expect(scorePreviewNodeForPlanSection(document.createTextNode("核心判断"), { heading: "核心判断" })).toBe(0);
  });

  it("finds exact plan section nodes by source node ancestry or document attributes", () => {
    const root = document.createElement("main");
    root.innerHTML = `
      <section data-plan-section-id="sec_1"><p id="source-match">源节点正文</p></section>
      <p id="attr-match" data-plan-section-id="sec_2">属性节点正文</p>
      <p id="image-match" data-plan-section-id="sec_3" data-ai-inline-image-slot="1">图片节点正文</p>
    `;
    Array.from(root.querySelectorAll("p")).forEach((node) => markRect(node));
    const sourceMatch = root.querySelector("#source-match") as Element;
    const attrMatch = root.querySelector("#attr-match") as Element;

    expect(findPreviewNodeForPlanSection({ planSectionId: "sec 1" }, { sourceNodes: [sourceMatch], doc: root })).toBe(
      sourceMatch
    );
    expect(findPreviewNodeForPlanSection({ sectionId: "sec 2" }, { doc: root })).toBe(attrMatch);
    expect(findPreviewNodeForPlanSection({ id: "sec 3" }, { doc: root, exactOnly: true })).toBeNull();
    expect(findPreviewNodeForPlanSection({ plan_section_id: "sec 1" }, { sourceNodes: [sourceMatch], doc: root })).toBe(
      sourceMatch
    );
    expect(findPreviewNodeForPlanSection(null, { doc: root })).toBeNull();
  });

  it("falls back to scored candidate matching unless exactOnly is enabled", () => {
    const root = document.createElement("main");
    root.innerHTML = `
      <p id="weak">泛泛而谈的段落</p>
      <h2 id="target">核心判断：产品增长路径</h2>
    `;
    Array.from(root.querySelectorAll("p,h2")).forEach((node) => markRect(node));
    const target = root.querySelector("#target") as Element;

    expect(findPreviewNodeForPlanSection({ heading: "核心判断", goal: "产品增长路径" }, { doc: root })).toBe(target);
    expect(findPreviewNodeForPlanSection({ heading: "核心判断" }, { doc: root, exactOnly: true })).toBeNull();
  });

  it("resolves intro paragraph candidates from explicit lead, source nodes, and document fallback", () => {
    const root = document.createElement("main");
    root.innerHTML = `
      <section data-plan-anchor-role="lead"><h2>开头标题</h2><p id="lead-child">这是开头正文段落</p></section>
      <p id="fallback">这是备用正文段落</p>
    `;
    markRect(root.querySelector("[data-plan-anchor-role='lead']") as Element);
    Array.from(root.querySelectorAll("p")).forEach((node) => markRect(node));
    const leadChild = root.querySelector("#lead-child") as Element;

    expect(previewIntroParagraphNode(root)).toBe(leadChild);

    const generatedCover = document.createElement("p");
    generatedCover.textContent = "这是一段封面正文";
    expect(isPreviewIntroCandidateNode(generatedCover, { isGeneratedCover: () => true })).toBe(false);

    const sourceIntro = visible(document.createElement("p"));
    sourceIntro.textContent = "这是来源节点正文段落";
    const emptyRoot = document.createElement("main");

    expect(previewIntroParagraphNode(emptyRoot, { sourceNodes: [sourceIntro] })).toBe(sourceIntro);
    expect(previewIntroParagraphNode(null)).toBeNull();
  });
});
