import { describe, expect, it } from "vitest";

import {
  extractContentTitle,
  extractHtmlTitle,
  extractMarkdownTitle,
  looksLikeDuplicateTitleText,
  separateLeadingHtmlTitle,
  separateLeadingTitle,
  separateLeadingTitleFromContent,
  stripLeadingDuplicateHtmlTitle,
  titleCompareKey,
} from "./contentTitle";

describe("contentTitle", () => {
  it("extracts a markdown h1 title and falls back when the first content is not h1", () => {
    expect(extractMarkdownTitle("\n# 主标题\n\n正文", "备用标题")).toBe("主标题");
    expect(extractMarkdownTitle("\n## 二级标题\n正文", "备用标题")).toBe("备用标题");
    expect(extractMarkdownTitle("", "备用标题")).toBe("备用标题");
  });

  it("extracts an html h1 title and supports the shared content format switch", () => {
    expect(extractHtmlTitle("<article><h1>主标题</h1><p>正文</p></article>", "备用标题")).toBe("主标题");
    expect(extractHtmlTitle("<p>正文</p>", "备用标题")).toBe("备用标题");
    expect(extractContentTitle("# Markdown 标题", "markdown", "")).toBe("Markdown 标题");
    expect(extractContentTitle("<h1>HTML 标题</h1>", "html", "")).toBe("HTML 标题");
  });

  it("normalizes noisy title text for duplicate comparison", () => {
    expect(titleCompareKey("文章标题：《AI 工具》！")).toBe("ai工具");
    expect(looksLikeDuplicateTitleText("当前标题：AI 工具", "AI 工具")).toBe(true);
    expect(looksLikeDuplicateTitleText("AI 工具快速指南", "AI 工具快速指南版")).toBe(true);
    expect(looksLikeDuplicateTitleText("完全不同的正文", "AI 工具快速指南")).toBe(false);
  });

  it("separates a leading markdown h1 from the body", () => {
    expect(separateLeadingTitle("\n# 主标题\n\n正文第一段\n正文第二段", "备用标题")).toEqual({
      title: "主标题",
      body: "正文第一段\n正文第二段",
    });

    expect(separateLeadingTitle("正文第一段", "备用标题")).toEqual({
      title: "备用标题",
      body: "正文第一段",
    });
  });

  it("separates a leading html h1 from the body", () => {
    expect(separateLeadingHtmlTitle("<h1>主标题</h1><p>正文</p>", "备用标题")).toEqual({
      title: "主标题",
      body: "<p>正文</p>",
    });

    expect(separateLeadingTitleFromContent("<h1>HTML 标题</h1><p>正文</p>", "html", "")).toEqual({
      title: "HTML 标题",
      body: "<p>正文</p>",
    });
  });

  it("removes or trims duplicate leading html title blocks", () => {
    const wrapper = document.createElement("div");
    wrapper.innerHTML = "<h2>AI 工具快速指南</h2><p>正文</p>";
    stripLeadingDuplicateHtmlTitle(wrapper, "AI 工具快速指南");
    expect(wrapper.innerHTML).toBe("<p>正文</p>");

    const prefixedWrapper = document.createElement("div");
    prefixedWrapper.innerHTML = "<p>AI 工具快速指南：正文开头继续说明</p>";
    stripLeadingDuplicateHtmlTitle(prefixedWrapper, "AI 工具快速指南");
    expect(prefixedWrapper.innerHTML).toBe("<p>正文开头继续说明</p>");
  });
});
