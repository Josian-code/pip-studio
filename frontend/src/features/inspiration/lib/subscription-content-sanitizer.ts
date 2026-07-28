import DOMPurify from "dompurify";

const ALLOWED_TAGS = [
  "a",
  "b",
  "blockquote",
  "br",
  "code",
  "del",
  "em",
  "figcaption",
  "figure",
  "h1",
  "h2",
  "h3",
  "h4",
  "h5",
  "h6",
  "hr",
  "i",
  "img",
  "li",
  "ol",
  "p",
  "pre",
  "s",
  "span",
  "strong",
  "sub",
  "sup",
  "table",
  "tbody",
  "td",
  "th",
  "thead",
  "tr",
  "u",
  "ul",
  "video",
];

const ALLOWED_ATTR = [
  "alt",
  "aria-label",
  "class",
  "controls",
  "height",
  "href",
  "loading",
  "poster",
  "rel",
  "src",
  "target",
  "title",
  "width",
];

/**
 * 对订阅正文做前端防御性净化，后端清洗仍是第一道边界。
 */
export function sanitizeSubscriptionContent(html: string | undefined): string {
  const sanitize = DOMPurify.sanitize as (source: string, config: unknown) => string;
  return sanitize(String(html || ""), {
    ALLOWED_ATTR,
    ALLOWED_TAGS,
    ALLOW_DATA_ATTR: false,
    FORBID_ATTR: ["onerror", "onload", "onclick", "style"],
    FORBID_TAGS: [
      "button",
      "embed",
      "form",
      "iframe",
      "input",
      "object",
      "script",
      "select",
      "style",
      "textarea",
    ],
  });
}
