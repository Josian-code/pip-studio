import type { InspirationIdea, InspirationPagination, InspirationRecord } from "../model/types";
import { parseApiUtcDateTime } from "@/shared/lib/dateTime";
import { appendQuery } from "@/shared/lib/query";

type DisplayRecord = InspirationRecord;

/**
 * 构建灵感列表的默认分页状态。
 */
export function defaultPagination(limit = 10): InspirationPagination {
  return {
    limit,
    offset: 0,
    total: 0,
    nextOffset: 0,
    hasMore: false,
  };
}

/**
 * 将后端分页快照归一成前端列表可直接消费的分页对象。
 */
export function normalizePagination(
  raw: DisplayRecord | null | undefined,
  loadedCount = 0,
  fallbackLimit = 10
): InspirationPagination {
  const limit = Number(raw?.["limit"] || fallbackLimit);
  const offset = Number(raw?.["offset"] || 0);
  const total = Number(raw?.["total"] || loadedCount);
  const nextOffset = Number(raw?.["nextOffset"] ?? offset + loadedCount);
  return {
    limit,
    offset,
    total,
    nextOffset,
    hasMore: Boolean(raw?.["hasMore"] ?? nextOffset < total),
  };
}

export function inspirationIdeaKey(item: DisplayRecord | null | undefined): string {
  return String(item?.["id"] || `${item?.["source"] || ""}:${ideaTitle(item)}`).trim();
}

/**
 * 追加灵感分页数据时按稳定业务 key 去重。
 */
export function mergeInspirationIdeas(existing: InspirationIdea[] = [], incoming: InspirationIdea[] = []) {
  const result: InspirationIdea[] = [];
  const indexByKey = new Map<string, number>();
  [...existing, ...incoming].forEach((item) => {
    const key = inspirationIdeaKey(item);
    if (!key) return;
    const existingIndex = indexByKey.get(key);
    if (existingIndex !== undefined) {
      result[existingIndex] = item;
      return;
    }
    indexByKey.set(key, result.length);
    result.push(item);
  });
  return result;
}

export function ideaPath(item: DisplayRecord | null | undefined): string {
  return String(item?.["url"] || item?.["sourceUrl"] || "");
}

export function ideaTitle(item: DisplayRecord | null | undefined): string {
  return String(item?.["displayTitle"] || item?.["translatedTitle"] || item?.["title"] || "未命名灵感");
}

export function ideaImage(item: DisplayRecord | null | undefined): string {
  return String(item?.["imageUrl"] || item?.["image"] || "");
}

export function formatIdeaPublishedTime(value: unknown): string {
  const text = String(value || "").trim();
  if (!text) return "";
  const parsed = parseApiUtcDateTime(text);
  if (!parsed) return text;
  const parts = new Intl.DateTimeFormat("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  })
    .formatToParts(parsed)
    .reduce<Record<string, string>>((result, part) => {
      result[part.type] = part.value;
      return result;
    }, {});
  return `${parts["year"]}-${parts["month"]}-${parts["day"]} ${parts["hour"]}:${parts["minute"]}`;
}

export function ideaTime(item: DisplayRecord | null | undefined): string {
  return formatIdeaPublishedTime(item?.["publishedAt"]) || String(item?.["timeLabel"] || "");
}

export function ideaCreatePath(item: DisplayRecord | null | undefined): string {
  const id = item?.["id"];
  const textId = typeof id === "number" && Number.isSafeInteger(id) ? String(id) : id;
  const hotspotId = typeof textId === "string" && /^[1-9]\d{0,18}$/.test(textId)
    && BigInt(textId) <= 9223372036854775807n ? textId : null;
  return appendQuery("/creation", {
    launchMode: "general",
    launchMethod: "inspiration",
    launchContentType: "article",
    ...(hotspotId ? { launchHotspotItemId: hotspotId } : {}),
  });
}

export function ideaCardClass(item: DisplayRecord | null | undefined, index: number): string {
  const variants = ["feature", "tall", "square", "wide", "compact", "tall", "wide", "square", "feature", "compact"];
  const source = String(item?.["source"] || "").toLowerCase();
  if (source.includes("google") || source.includes("hacker")) return "wide";
  return variants[index % variants.length] || "compact";
}

export function ideaKind(item: DisplayRecord | null | undefined): string {
  const contentType = String(item?.["contentType"] || "").trim().toLowerCase();
  if (["image", "video", "audio"].includes(contentType)) return contentType;
  if (["news", "post", "rss", "forum", "repo", "stock"].includes(contentType)) return "article";
  const tags = Array.isArray(item?.["tags"]) ? item["tags"] : [];
  const text =
    `${item?.["source"] || ""} ${tags.join(" ")} ${item?.["url"] || ""} ${item?.["imageUrl"] || ""} ${ideaTitle(item)} ${item?.["summary"] || ""}`.toLowerCase();
  if (text.includes("image") || text.includes("图片") || text.match(/\.(png|jpg|jpeg|webp|gif)(\?|$)/)) return "image";
  if (text.includes("video") || text.includes("视频") || text.includes("youtube") || text.includes("bilibili"))
    return "video";
  if (text.includes("audio") || text.includes("podcast") || text.includes("播客") || text.includes("音频"))
    return "audio";
  return "article";
}

export function ideaTypeLabel(item: DisplayRecord | null | undefined): string {
  const labels: Record<string, string> = {
    image: "图片灵感",
    video: "视频灵感",
    audio: "音频灵感",
    article: "文章灵感",
  };
  return labels[ideaKind(item)] || "灵感";
}

export function ideaMark(item: DisplayRecord | null | undefined): string {
  const marks: Record<string, string> = {
    image: "图",
    video: "影",
    audio: "声",
    article: "文",
  };
  return marks[ideaKind(item)] || "想";
}

export function ideaTags(item: DisplayRecord | null | undefined): string[] {
  const explicit = Array.isArray(item?.["tags"])
    ? item["tags"].map((tag) => String(tag || "").trim()).filter(Boolean)
    : [];
  const fallback = [item?.["regionLabel"], item?.["sourceHost"], item?.["source"]]
    .map((tag) => String(tag || "").trim())
    .filter(Boolean);
  return [...explicit, ...fallback].slice(0, 3);
}
