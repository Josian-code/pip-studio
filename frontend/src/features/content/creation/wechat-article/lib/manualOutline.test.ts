import { describe, expect, it } from "vitest";

import { extractManualDraftOutline, WECHAT_WRITING_TIPS } from "./manualOutline";

describe("manualOutline", () => {
  it("keeps writing tip copy unchanged", () => {
    expect(WECHAT_WRITING_TIPS).toEqual([
      {
        label: "标题",
        title: "先给读者一个明确收益",
        desc: "标题别只写概念，最好能让人一眼知道看完能解决什么问题。",
      },
      {
        label: "开头",
        title: "前三段不要铺太久背景",
        desc: "先点出冲突、变化或反常识判断，再补背景，读者更容易继续看。",
      },
      {
        label: "段落",
        title: "一段只讲一个意思",
        desc: "长段容易散，公众号阅读更适合短段、明确转折和清楚的小结。",
      },
      {
        label: "小标题",
        title: "小标题承担导航作用",
        desc: "每个小标题都应该能概括这一节观点，而不是只做装饰。",
      },
      {
        label: "结尾",
        title: "结尾要有收束动作",
        desc: "可以用总结、行动建议、提问或关注提示收尾，不要突然停住。",
      },
    ]);
  });

  it("extracts markdown headings as manual outline rows", () => {
    expect(extractManualDraftOutline("# 标题\n正文\n### 小节 <em>重点</em>\n##### 子标题", "markdown")).toEqual([
      {
        label: "H1",
        title: "标题",
        desc: "来自当前正文标题",
      },
      {
        label: "H3",
        title: "小节 重点",
        desc: "来自当前正文标题",
      },
      { label: "H5", title: "子标题", desc: "来自当前正文标题" },
    ]);
  });

  it("keeps headings, paragraphs and images in their preview order", () => {
    expect(
      extractManualDraftOutline(
        '<h1>AI&nbsp;趋势</h1><p>正<strong>文</strong></p><p data-template-block="image" data-image-caption="现场照片"><img alt="原图"><span>现场照片</span></p><p>结尾</p><h6>细节</h6>',
        "html"
      )
    ).toMatchObject([
      { label: "H1", title: "AI 趋势", sourceIndex: 0 },
      { label: "正文", title: "正文", sourceIndex: 1 },
      { label: "图片", title: "现场照片", sourceIndex: 2 },
      { label: "正文", title: "结尾", sourceIndex: 3 },
      { label: "H6", title: "细节", sourceIndex: 4 },
    ]);
  });

  it("includes headings through the end of a long article", () => {
    const content = Array.from({ length: 14 }, (_, index) => `## 标题${index + 1}`).join("\n");
    const rows = extractManualDraftOutline(content, "markdown");

    expect(rows).toHaveLength(14);
    expect(rows[0]?.title).toBe("标题1");
    expect(rows[rows.length - 1]?.title).toBe("标题14");
  });

  it("falls back to plain content summary when there are no headings", () => {
    expect(extractManualDraftOutline("<p>已经写好的正文</p>", "html")).toMatchObject([
      {
        label: "正文",
        title: "已经写好的正文",
      },
    ]);

    const longText = "一".repeat(59);
    expect(extractManualDraftOutline(longText, "markdown")).toEqual([
      {
        label: "正文",
        title: "已写正文",
        desc: `${longText.slice(0, 58)}...`,
      },
    ]);
  });

  it("returns empty rows for blank content", () => {
    expect(extractManualDraftOutline("   ", "markdown")).toEqual([]);
    expect(extractManualDraftOutline(null, "html")).toEqual([]);
  });
});
