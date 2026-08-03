import DOMPurify from "dompurify";
import { marked } from "marked";

import type { InspirationSubscriptionDetail } from "../api";

type SubscriptionContentFormat = InspirationSubscriptionDetail["contentFormat"];

const HTML_ELEMENT_PATTERN = /<\/?[a-z][^>]*>/i;

const ALLOWED_TAGS = [
  "a",
  "abbr",
  "address",
  "article",
  "aside",
  "audio",
  "b",
  "bdi",
  "bdo",
  "blockquote",
  "br",
  "caption",
  "cite",
  "code",
  "col",
  "colgroup",
  "dd",
  "del",
  "details",
  "dfn",
  "div",
  "dl",
  "dt",
  "em",
  "figcaption",
  "figure",
  "footer",
  "h1",
  "h2",
  "h3",
  "h4",
  "h5",
  "h6",
  "header",
  "hr",
  "i",
  "img",
  "ins",
  "kbd",
  "li",
  "main",
  "mark",
  "nav",
  "ol",
  "p",
  "picture",
  "pre",
  "q",
  "rp",
  "rt",
  "ruby",
  "s",
  "samp",
  "section",
  "small",
  "source",
  "span",
  "strike",
  "strong",
  "sub",
  "summary",
  "sup",
  "table",
  "tbody",
  "td",
  "tfoot",
  "th",
  "thead",
  "time",
  "track",
  "tr",
  "tt",
  "u",
  "ul",
  "var",
  "video",
];

const ALLOWED_ATTR = [
  "alt",
  "aria-label",
  "class",
  "colspan",
  "controls",
  "datetime",
  "decoding",
  "default",
  "dir",
  "height",
  "href",
  "kind",
  "label",
  "lang",
  "loading",
  "loop",
  "media",
  "muted",
  "playsinline",
  "poster",
  "preload",
  "referrerpolicy",
  "rel",
  "rowspan",
  "sizes",
  "src",
  "srcset",
  "srclang",
  "target",
  "title",
  "type",
  "width",
];

/**
 * 对订阅正文做前端防御性净化，后端清洗仍是第一道边界。
 */
export function sanitizeSubscriptionContent(html: string | undefined): string {
  const sanitize = DOMPurify.sanitize as (source: string, config: unknown) => string;
  const sanitized = sanitize(String(html || ""), {
    ALLOWED_ATTR,
    ALLOWED_TAGS,
    ALLOW_DATA_ATTR: false,
    FORBID_ATTR: ["onerror", "onload", "onclick", "style"],
    FORBID_TAGS: ["button", "embed", "form", "iframe", "input", "object", "script", "select", "style", "textarea"],
  });
  if (!sanitized) return "";

  const parsed = new DOMParser().parseFromString(sanitized, "text/html");
  parsed.body.querySelectorAll("a[href]").forEach((link) => {
    const href = String(link.getAttribute("href") || "").trim();
    if (/^https?:\/\//i.test(href)) {
      link.setAttribute("target", "_blank");
      link.setAttribute("rel", "noopener noreferrer nofollow");
    }
  });
  parsed.body.querySelectorAll("video, audio").forEach((media) => {
    media.removeAttribute("autoplay");
    media.setAttribute("controls", "");
    media.setAttribute("preload", "metadata");
    if (media.tagName.toLowerCase() === "video") {
      media.setAttribute("playsinline", "");
    }
  });
  return parsed.body.innerHTML;
}

/**
 * 生成详情态嵌入播放器地址，关闭上游地址携带的自动播放和静音参数。
 */
export function disableEmbeddedMediaAutoplay(source: string | undefined): string {
  const value = String(source || "").trim();
  if (!value) return "";
  try {
    const url = new URL(value);
    url.searchParams.set("autoplay", "0");
    url.searchParams.delete("mute");
    url.searchParams.delete("muted");
    return url.toString();
  } catch {
    return value
      .replace(/([?&]autoplay=)(?:1|true)/gi, (_match, prefix: string) => `${prefix}0`)
      .replace(/[?&](?:mute|muted)=(?:1|true)/gi, "");
  }
}

/**
 * 按来源声明格式生成可安全展示的富正文。HTML 和 Markdown 都必须经过同一净化边界。
 */
export function renderSubscriptionContentHtml(
  content: string | undefined,
  format: SubscriptionContentFormat | undefined
): string {
  const source = unwrapCdata(String(content || ""));
  const resolvedFormat = resolveSubscriptionContentFormat(source, format);
  if (!source || (resolvedFormat !== "html" && resolvedFormat !== "markdown")) return "";
  const html =
    resolvedFormat === "markdown" ? marked.parse(source, { async: false, breaks: false, gfm: true }) : source;
  return sanitizeSubscriptionContent(String(html));
}

/**
 * 兼容历史数据缺少正文格式的情况，只补格式判断，不改变正文内容。
 */
export function resolveSubscriptionContentFormat(
  content: string | undefined,
  format: SubscriptionContentFormat | undefined
): Exclude<SubscriptionContentFormat, "none"> {
  const source = unwrapCdata(String(content || ""));
  if (format === "html" || format === "markdown") return format;
  if (HTML_ELEMENT_PATTERN.test(source)) return "html";
  return "text";
}

function unwrapCdata(value: string): string {
  const source = value.trim();
  return source.startsWith("<![CDATA[") && source.endsWith("]]>")
    ? source.slice(9, -3).trim()
    : value;
}

/**
 * 收集正文中已经内嵌展示的媒体 URL，供类型化详情避免再次重复绘制同一媒体。
 */
export function subscriptionContentMediaUrls(
  content: string | undefined,
  format: SubscriptionContentFormat | undefined
): string[] {
  const html = renderSubscriptionContentHtml(content, format);
  if (!html) return [];

  const parsed = new DOMParser().parseFromString(html, "text/html");
  const urls = new Set<string>();
  parsed.body
    .querySelectorAll("img[src], video[src], video[poster], audio[src], source[src], track[src]")
    .forEach((element) => {
      for (const attribute of ["src", "poster"]) {
        const value = String(element.getAttribute(attribute) || "").trim();
        if (value) urls.add(value);
      }
    });
  return [...urls];
}

/**
 * 判断正文是否已经内嵌指定类型的媒体元素。
 */
export function subscriptionContentHasMedia(
  content: string | undefined,
  format: SubscriptionContentFormat | undefined,
  mediaType: "audio" | "image" | "video"
): boolean {
  const html = renderSubscriptionContentHtml(content, format);
  if (!html) return false;
  const parsed = new DOMParser().parseFromString(html, "text/html");
  return Boolean(parsed.body.querySelector(mediaType === "image" ? "img" : mediaType));
}
