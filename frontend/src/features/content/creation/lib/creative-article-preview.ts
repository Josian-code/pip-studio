import { Marked } from "marked";
import DOMPurify from "dompurify";

/** 新中立正文预览预算，超出保留原文查看，不截出看似完整的预览。 */
export const CREATIVE_PREVIEW_LIMIT = 200_000;
/** 只负责预览，不把渲染结果写回原 Markdown；不加载任何远程媒体。 */
const parser = new Marked({ async: false, renderer: { html: () => "", image: () => "" } });

/**
 * 通过已有 Marked 与 DOMPurify 生成受限预览。
 * 不渲染原始 HTML、不保留链接目标或任何资源属性，不解释平台模板。
 */
export function creativeArticlePreview(markdown: string): string {
  if (!DOMPurify.sanitize || markdown.length > CREATIVE_PREVIEW_LIMIT) return "";
  return DOMPurify.sanitize(parser.parse(markdown, { async: false }), {
    ALLOWED_TAGS: [
      "p",
      "br",
      "strong",
      "em",
      "del",
      "blockquote",
      "h1",
      "h2",
      "h3",
      "h4",
      "h5",
      "h6",
      "ul",
      "ol",
      "li",
      "pre",
      "code",
      "hr",
      "table",
      "thead",
      "tbody",
      "tr",
      "th",
      "td",
      "a",
    ],
    ALLOWED_ATTR: [],
    ALLOW_DATA_ATTR: false,
    ALLOW_ARIA_ATTR: false,
  });
}
