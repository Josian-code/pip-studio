import { collectHtmlSourceLogicalBlocks } from "./htmlSourceBlocks";

type ManualOutlineItem = {
  sourceIndex?: number;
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
    const template = document.createElement("template");
    template.innerHTML = source;
    const root = template.content;
    root.querySelectorAll("script,style,template,[data-template-cover-hidden]").forEach(node => node.remove());
    const indexes = new Map<Element, number>(collectHtmlSourceLogicalBlocks(root).map((node, i) => [node, i]));
    let text = "";
    function add(label: string, value: string, index?: number) {
      const title = value.replace(/[\s\u200b]+/g, " ").trim();
      if (title) rows.push({ label, title: title.length > 58 ? `${title.slice(0, 58)}…` : title, desc: "", ...(index !== undefined && { sourceIndex: index }) });
    }
    function flush(label: string, index?: number) { add(label, text, index); text = ""; }
    function walk(node: Node, label: string, index?: number) {
      if (node.nodeType === 3) { text += node.textContent; return; }
      if (node.nodeType !== 1) return;
      const el = node as Element;
      const tag = el.tagName.toLowerCase();
      const block = el.matches("p,div,section,figure,h1,h2,h3,h4,h5,h6,blockquote,ul,ol,li,pre,table,hr,br,img");
      if (block) flush(label, index);
      const target = indexes.get(el) ?? index;
      const nextLabel = /^h[1-6]$/.test(tag) ? tag.toUpperCase() : ({ blockquote: "引用", pre: "代码", li: "列表", table: "表格" }[tag] ?? label);
      if (el.matches('[data-template-block="image"],figure') && el.querySelector('img,[data-pip-image-placeholder]')) {
        const caption = el.querySelector("figcaption,[data-pip-image-caption],:scope > img + span")?.textContent || el.getAttribute("data-image-caption");
        const images = el.querySelectorAll("img");
        if (!images.length) add("图片", caption || "图片占位", target);
        images.forEach(img => add("图片", caption || img.alt || "正文插图", target));
      } else if (tag === "img") add("图片", el.getAttribute("alt") || "正文插图", target);
      else if (tag === "hr") add("分隔线", "分隔线", target);
      else if (tag === "table") add("表格", el.textContent || "表格", target);
      else el.childNodes.forEach(child => walk(child, nextLabel, target));
      if (block) flush(nextLabel, target);
    }
    root.childNodes.forEach(node => walk(node, "正文"));
    flush("正文");
    return rows;
  } else {
    const headingPattern = /^(#{1,6})[ \t]+(.+)$/gm;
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
  if (rows.length) return rows;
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
