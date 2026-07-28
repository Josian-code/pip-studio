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

export type AssistantCard = DisplayRecord & {
  rows?: Array<{ actions?: unknown[] } & DisplayRecord> | undefined;
  items?: DisplayRecord[] | undefined;
};

type AssistantTurn = {
  statusMessages?: unknown[] | undefined;
};

export function mergeDashboardIdeas(existing: DisplayRecord[] = [], incoming: DisplayRecord[] = []) {
  return mergeInspirationIdeas(existing, incoming);
}

export function normalizeAssistantTurn(item: DisplayRecord) {
  return {
    id: `history-${item["id"]}`,
    text: String(item["userMessage"] || ""),
    statusMessages: [],
    assistantText: String(item["assistantText"] || ""),
    cards: Array.isArray(item["cards"]) ? item["cards"] : [],
    loading: false,
    error: item["status"] === "failed" ? "这次问答没有完整结束。" : "",
  };
}

export function tagClass(tone = ""): string {
  return tone ? `tag ${tone}` : "tag";
}

export function hasRowActions(card: AssistantCard | null | undefined): boolean {
  return (card?.rows || []).some((row) => row.actions?.length);
}

export function latestStatus(turn: unknown): string {
  const statusMessages = turn && typeof turn === "object" ? (turn as AssistantTurn).statusMessages || [] : [];
  return String(statusMessages[statusMessages.length - 1] || "正在理解你的意图");
}

export function isStickerWork(item: DisplayRecord | null | undefined): boolean {
  const kind = String(item?.["contentKind"] || item?.["sourceType"] || item?.["sourceTypeLabel"] || "").toLowerCase();
  return kind.includes("sticker") || kind.includes("贴图");
}

export function workPath(item: DisplayRecord): string {
  const contentItemId = item["contentItemId"] || item["stickerDraftId"] || item["draftId"] || item["id"];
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

export function summarizeAssistantCard(card: AssistantCard | null | undefined): string {
  const parts = [card?.["title"], card?.["desc"], card?.["body"]];
  if (Array.isArray(card?.items)) {
    parts.push(...card.items.slice(0, 6).map((item) => [item["title"], item["desc"]].filter(Boolean).join("：")));
  }
  if (Array.isArray(card?.rows)) {
    parts.push(
      ...card.rows.slice(0, 6).map((row) => [row["title"], row["status"], row["time"]].filter(Boolean).join(" / "))
    );
  }
  return parts.filter(Boolean).join("；");
}
