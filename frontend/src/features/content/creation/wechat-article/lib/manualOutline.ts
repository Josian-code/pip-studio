type ManualOutlineItem = {
  label: string;
  title: string;
  desc: string;
};

export const WECHAT_WRITING_TIPS: ManualOutlineItem[] = [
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
];

function decodeHtmlText(value: unknown): string {
  const raw = String(value || "");
  if (!raw) return "";
  if (typeof document === "undefined") {
    return raw
      .replace(/&nbsp;/g, " ")
      .replace(/&amp;/g, "&")
      .replace(/&lt;/g, "<")
      .replace(/&gt;/g, ">")
      .replace(/&quot;/g, '"')
      .replace(/&#39;/g, "'");
  }
  const textarea = document.createElement("textarea");
  textarea.innerHTML = raw;
  return textarea.value;
}

function cleanOutlineText(value: unknown): string {
  return decodeHtmlText(String(value || "").replace(/<[^>]+>/g, " "))
    .replace(/\s+/g, " ")
    .trim();
}

export function extractManualDraftOutline(content: unknown, contentFormat: unknown): ManualOutlineItem[] {
  const source = String(content || "");
  if (!source.trim()) return [];
  const rows: ManualOutlineItem[] = [];
  if (String(contentFormat || "").toLowerCase() === "html") {
    const headingPattern = /<h([1-4])\b[^>]*>([\s\S]*?)<\/h\1>/gi;
    let match: RegExpExecArray | null;
    while ((match = headingPattern.exec(source))) {
      const title = cleanOutlineText(match[2]);
      if (title) {
        rows.push({
          label: `H${match[1]}`,
          title,
          desc: "来自当前正文标题",
        });
      }
    }
  } else {
    const headingPattern = /^(#{1,4})\s+(.+)$/gm;
    let match: RegExpExecArray | null;
    while ((match = headingPattern.exec(source))) {
      const title = cleanOutlineText(match[2] || "");
      if (title) {
        rows.push({
          label: `H${(match[1] || "").length}`,
          title,
          desc: "来自当前正文标题",
        });
      }
    }
  }
  if (rows.length) return rows.slice(0, 12);
  const plainText = cleanOutlineText(source);
  return plainText
    ? [
        {
          label: "正文",
          title: "已写正文",
          desc: plainText.length > 58 ? `${plainText.slice(0, 58)}...` : plainText,
        },
      ]
    : [];
}
