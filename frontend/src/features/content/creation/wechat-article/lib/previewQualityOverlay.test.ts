import { beforeEach, describe, expect, it } from "vitest";

import {
  applyPreviewQualityMarks,
  clearPreviewQualityMarks,
  hasPreviewQualityMark,
  PREVIEW_QUALITY_MARK_CLASS,
  removePreviewQualityMarkState,
} from "./previewQualityOverlay";

function markedNodes(): Element[] {
  return Array.from(document.body.querySelectorAll(`.${PREVIEW_QUALITY_MARK_CLASS}`));
}

describe("previewQualityOverlay", () => {
  beforeEach(() => {
    document.head.innerHTML = "";
    document.body.innerHTML = "";
  });

  it("does not inject styles or marks when disabled or empty", () => {
    document.body.innerHTML = '<p data-preview-source-index="1">这是一段足够长的正文内容</p>';

    applyPreviewQualityMarks(document, {
      enabled: false,
      marks: [{ level: "ai", label: "高 AI", reason: "测试" }],
    });

    expect(markedNodes()).toHaveLength(0);
    expect(document.getElementById("pip-preview-quality-style")).toBeNull();

    applyPreviewQualityMarks(document, {
      enabled: true,
      marks: [],
    });

    expect(markedNodes()).toHaveLength(0);
    expect(document.getElementById("pip-preview-quality-style")).toBeNull();
  });

  it("marks source nodes while excluding title, tail, table and code content", () => {
    document.body.innerHTML = `
      <article>
        <h1 data-preview-source-role="title" data-preview-source-index="0">标题内容足够长但是不能标记</h1>
        <p data-preview-source-index="1">第一段有足够长的正文内容用于标记</p>
        <p data-preview-source-index="2">第二段也有足够长的正文内容用于标记</p>
        <table><tbody><tr><td data-preview-source-index="3">表格内容也很长但是不能标记</td></tr></tbody></table>
        <pre data-preview-source-index="4">代码块内容也很长但是不能标记</pre>
        <p data-standard-tail="1" data-preview-source-index="5">标准尾部内容足够长但不能标记</p>
      </article>
    `;

    applyPreviewQualityMarks(document, {
      enabled: true,
      marks: [
        { level: "human", label: "更像真人", reason: "表达自然" },
        { level: "unknown", reason: "" },
      ],
    });

    const nodes = markedNodes();
    expect(nodes).toHaveLength(2);
    const first = nodes[0];
    const second = nodes[1];
    expect(first).toBeDefined();
    expect(second).toBeDefined();
    expect(first?.getAttribute("data-preview-ai-mark")).toBe("human");
    expect(first?.classList.contains(`${PREVIEW_QUALITY_MARK_CLASS}--human`)).toBe(true);
    expect(first?.getAttribute("title")).toBe("更像真人：表达自然");
    expect(second?.getAttribute("data-preview-ai-mark")).toBe("suspect");
    expect(second?.classList.contains(`${PREVIEW_QUALITY_MARK_CLASS}--suspect`)).toBe(true);
    expect(second?.getAttribute("title")).toBe("AI 味标记：暂无原因");
  });

  it("maps fewer marks across more fallback target nodes using the existing proportional rule", () => {
    document.body.innerHTML = `
      <section>
        <p>第一段有足够长的正文内容</p>
        <p>第二段有足够长的正文内容</p>
        <p>第三段有足够长的正文内容</p>
        <p>第四段有足够长的正文内容</p>
      </section>
    `;

    applyPreviewQualityMarks(document, {
      enabled: true,
      marks: [
        { level: "likely_human", label: "接近真人", reason: "前半部分" },
        { level: "ai", label: "AI 痕迹", reason: "后半部分" },
      ],
    });

    expect(markedNodes().map((node) => node.getAttribute("data-preview-ai-mark"))).toEqual([
      "likely_human",
      "likely_human",
      "ai",
      "ai",
    ]);
  });

  it("keeps preview quality style injection singleton across repeated applications", () => {
    document.body.innerHTML = '<p data-preview-source-index="1">这是一段足够长的正文内容</p>';

    applyPreviewQualityMarks(document, {
      enabled: true,
      marks: [{ level: "ai", label: "AI 痕迹", reason: "第一次" }],
    });
    applyPreviewQualityMarks(document, {
      enabled: true,
      marks: [{ level: "human", label: "真人表达", reason: "第二次" }],
    });

    expect(document.head.querySelectorAll("#pip-preview-quality-style")).toHaveLength(1);
    const node = markedNodes()[0];
    expect(node).toBeDefined();
    expect(node?.getAttribute("data-preview-ai-mark")).toBe("human");
    expect(node?.classList.contains(`${PREVIEW_QUALITY_MARK_CLASS}--ai`)).toBe(false);
    expect(node?.getAttribute("title")).toBe("真人表达：第二次");
  });

  it("detects and removes mark state without touching unrelated nodes", () => {
    document.body.innerHTML = `
      <p class="${PREVIEW_QUALITY_MARK_CLASS} ${PREVIEW_QUALITY_MARK_CLASS}--ai" data-preview-ai-mark="ai" title="AI 味标记：原因">被标记内容</p>
      <p class="other-node" title="保留标题">未标记内容</p>
    `;
    const marked = document.body.querySelector(`.${PREVIEW_QUALITY_MARK_CLASS}`);
    const other = document.body.querySelector(".other-node");

    expect(hasPreviewQualityMark(marked)).toBe(true);
    expect(hasPreviewQualityMark(other)).toBe(false);

    clearPreviewQualityMarks(document);

    expect(hasPreviewQualityMark(marked)).toBe(false);
    expect(marked?.getAttribute("title")).toBeNull();
    expect(other?.getAttribute("title")).toBe("保留标题");
  });

  it("keeps the existing data-attribute detection behavior for standalone nodes", () => {
    const node = document.createElement("span");
    node.setAttribute("data-preview-ai-mark", "ai");
    node.setAttribute("title", "AI 味标记：原因");

    expect(hasPreviewQualityMark(node)).toBe(true);

    removePreviewQualityMarkState(node);

    expect(hasPreviewQualityMark(node)).toBe(false);
    expect(node.hasAttribute("title")).toBe(false);
  });
});
