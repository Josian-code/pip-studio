import type { InspirationSubscriptionDetail, InspirationSubscriptionItem } from "../api";
import { find } from "linkifyjs";

const xPost = /^https?:\/\/(?:www\.)?(?:x|twitter)\.com\/(?!i\/)(\w{1,15})\/status\/\d+(?:[/?#]|$)/i;
function xAuthor(item: InspirationSubscriptionItem) {
  return xPost.exec(item.sourceUrl || "")?.[1] || xPost.exec(item.canonicalUrl || "")?.[1];
}

export function displayMetadata(value?: string) {
  const text = value?.trim() || "";
  return /^(?:unknown|unavailable|未知|未记录)$/i.test(text) ? "" : text;
}

export function socialAuthor(item: InspirationSubscriptionItem) {
  const handle = xAuthor(item);
  return displayMetadata(item.author) || (handle ? `@${handle}` : "");
}

function plainText(value = "") {
  if (!/[<&]/.test(value)) return value.trim();
  const body = new DOMParser().parseFromString(value, "text/html").body;
  body.querySelectorAll("br").forEach(br => br.replaceWith("\n"));
  body.querySelectorAll("p,div,li,blockquote").forEach(block => block.append("\n"));
  return (body.textContent || "").trim();
}

export function socialPostText(item: InspirationSubscriptionItem) {
  const title = plainText(item.title);
  const summary = plainText(item.summary);
  // Older feeds may only retain the flattened attachment label, without its HTML link.
  if (title && summary.startsWith(title + " Media") && xAuthor(item)
      && item.mediaPreview?.some(m => m.type === "video" && m.sourceUrl?.startsWith("https://video.twimg.com/"))) {
    const tail = summary.slice((title + " Media").length);
    if (!tail || /^ https?:\/\/(?:x|twitter)\.com\/\S+$/i.test(tail)) return title + tail;
  }
  return summary.length > title.length ? summary : title || summary;
}

type PostPart = { text: string; href?: string };

export const quotedStatusUrl = /^https?:\/\/(?:www\.)?(?:x|twitter)\.com\/(?!i\/)([a-z0-9_]{1,15})\/status\/(\d+)\/?(?:[?#].*)?$/i;

// Some feeds wrap the quoted permalink in a paragraph or span inside a blockquote.
export function detailQuote(detail: InspirationSubscriptionDetail, body?: HTMLElement) {
  const ownId = [detail.sourceUrl, detail.canonicalUrl].map(url => xPost.exec(url || "")?.[0])
    .find(Boolean)?.match(/\/status\/(\d+)/i)?.[1];
  if (!ownId) return;
  const quoted = detail.socialContext?.quotedPost;
  const id = quoted?.sourcePostId;
  const handle = quoted?.author?.handle?.replace(/^@/, "");
  if (id && id !== ownId && /^\d+$/.test(id) && handle && /^[a-z0-9_]{1,15}$/i.test(handle)) {
    return { href: `https://x.com/${handle}/status/${id}`, text: plainText(quoted?.body) };
  }
  const links = Array.from(body?.querySelectorAll<HTMLAnchorElement>("blockquote a[href]") || []);
  for (const link of links.reverse()) {
    const href = link.getAttribute("href") || "";
    const target = quotedStatusUrl.exec(href);
    if (target && target[2] !== ownId && (id === target[2] || link.closest("blockquote")?.textContent?.trim() === link.textContent?.trim()))
      return { href, text: link.textContent?.trim() || href };
  }
  return undefined;
}

export function socialQuote(item: InspirationSubscriptionItem) {
  const explicit = item.postLinks?.find(link => link.parentPostText != null && quotedStatusUrl.test(link.href));
  if (explicit) return explicit;
  if (!xAuthor(item)) return;
  const text = socialPostText(item);
  const tail = /(?:^|\s)(https?:\/\/\S+)$/i.exec(text);
  if (!tail) return;
  const label = tail[1]!;
  const href = item.postLinks?.find(link => link.text === label)?.href || label;
  const status = quotedStatusUrl.exec(href);
  if (!status || [item.sourceUrl, item.canonicalUrl].some(url => quotedStatusUrl.exec(url || "")?.[2] === status[2])) return;
  return { text: label, href, parentPostText: text.slice(0, tail.index).trimEnd() };
}

export function socialPostParts(item: InspirationSubscriptionItem, quote = socialQuote(item)): PostPart[] {
  const text = quote?.parentPostText ?? socialPostText(item);
  const parts: PostPart[] = [];
  const mentions = Boolean(xAuthor(item));
  function plain(s: string) {
    let from = 0;
    if (mentions) for (const m of s.matchAll(/(?<![\w.@/])@([A-Za-z0-9_]{1,15})(?![\w@])/g)) {
      parts.push({ text: s.slice(from, m.index) }, { text: m[0], href: "https://x.com/" + m[1] });
      from = m.index + m[0].length;
    }
    if (from < s.length) parts.push({ text: s.slice(from) });
  }
  function auto(s: string) {
    let from = 0;
    for (const link of find(s)) {
      plain(s.slice(from, link.start));
      parts.push(link.type === "url" && /^https?:\/\//i.test(link.value)
        ? { text: link.value, href: link.href } : { text: link.value });
      from = link.end;
    }
    plain(s.slice(from));
  }
  let from = 0;
  for (const link of item.postLinks || []) {
    if (link === quote) continue;
    if (!link.text || !/^https?:\/\//i.test(link.href)) continue;
    const at = text.indexOf(link.text, from);
    if (at < 0) continue;
    auto(text.slice(from, at));
    parts.push({ text: link.text, href: link.href });
    from = at + link.text.length;
  }
  auto(text.slice(from));
  return parts;
}

export function socialBody(detail: InspirationSubscriptionDetail) {
  const body = detail.contentBody || "";
  if (!xAuthor(detail) || detail.contentFormat !== "html" || !body.includes("<a")) return body;
  const mediaUrls = new Set(detail.media.filter(m => m.playbackAvailable).map(m => m.sourceUrl));
  const doc = new DOMParser().parseFromString(body, "text/html");
  let changed = false;
  for (const link of doc.body.querySelectorAll("p > a:only-child")) {
    const p = link.parentElement!;
    if (!link.closest("blockquote") && !p.querySelector("img,video,audio") && p.textContent?.trim() === "Media" && link.textContent?.trim() === "Media" &&
        mediaUrls.has(link.getAttribute("href") || "")) {
      p.remove();
      changed = true;
    }
  }
  return changed ? doc.body.innerHTML : body;
}
