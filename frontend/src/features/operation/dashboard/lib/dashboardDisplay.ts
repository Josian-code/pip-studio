import {
  defaultPagination,
  ideaCardClass,
  ideaCreatePath,
  ideaImage,
  ideaKind,
  ideaMark,
  ideaPath,
  ideaTags,
  ideaTime,
  ideaTitle,
  ideaTypeLabel,
  mergeInspirationIdeas,
  normalizePagination,
} from "@/entities/inspiration";
import { appendQuery } from "@/shared/lib/query";
import type { HomeRecord } from "../model/state";

type DisplayRecord = HomeRecord;

export function mergeDashboardIdeas(existing: DisplayRecord[] = [], incoming: DisplayRecord[] = []) {
  return mergeInspirationIdeas(existing, incoming);
}

export function isStickerWork(item: DisplayRecord | null | undefined): boolean {
  const kind = String(item?.["contentKind"] || item?.["sourceType"] || item?.["sourceTypeLabel"] || "").toLowerCase();
  return kind.includes("sticker") || kind.includes("贴图");
}

export function workPath(item: DisplayRecord): string {
  const contentItemId = item["contentItemId"] || item["stickerDraftId"] || item["draftId"] || item["id"];
  if (item["isCurrentWork"] && contentItemId) return appendQuery("/creation", { itemId: String(contentItemId) });
  if (isStickerWork(item)) {
    return appendQuery("/stickers/edit", { contentItemId: String(contentItemId || "") });
  }
  if (item["status"] === "published") {
    return appendQuery("/publish", { contentItemId: String(contentItemId || ""), mode: "view" });
  }
  return appendQuery("/articles/edit", { contentItemId: String(contentItemId || "") });
}

export function workCardClass(item: DisplayRecord | null | undefined, index: number): string {
  const variants = ["feature", "compact", "tall", "square", "compact", "tall", "feature", "square"];
  if (item?.["status"] === "published") return "feature";
  if (item?.["status"] === "ready_to_publish") return "tall";
  return variants[index % variants.length] || "compact";
}

export {
  defaultPagination,
  ideaCardClass,
  ideaCreatePath,
  ideaImage,
  ideaKind,
  ideaMark,
  ideaPath,
  ideaTags,
  ideaTime,
  ideaTitle,
  ideaTypeLabel,
  normalizePagination,
};
