import { normalizePlan } from "./stickerPlan";
import type { StickerDraftPayload, StickerPlan, StickerRecord } from "../types";
import {
  getStudioStorageJson,
  listStudioStorageKeys,
  removeStudioStorageItem,
  setStudioStorageJson,
  studioStorageKey,
} from "@/shared/lib/storage";

const STORAGE_PREFIX = studioStorageKey("sticker-draft:");

function draftStorageKey(id: unknown): string {
  return `${STORAGE_PREFIX}${String(id)}`;
}

export interface StickerDraftRecord {
  id: string;
  plan?: StickerPlan | undefined;
  payload?: StickerDraftPayload | undefined;
  planCommandRequest?: StickerPlanCommandRequest | undefined;
  createdAt?: string | undefined;
  updatedAt?: string | undefined;
  [key: string]: unknown;
}

/** 创建规划 Command 前冻结在本地草稿中的原请求键及账号范围。 */
export interface StickerPlanCommandRequest {
  idempotencyKey: string;
  workspaceId: string;
  accountId: string;
}

function isRecord(value: unknown): value is StickerRecord {
  return value !== null && typeof value === "object";
}

function cloneJson(value: unknown): StickerRecord {
  return JSON.parse(JSON.stringify(value || {}));
}

function fieldOf(source: unknown, key: string): unknown {
  if ((source !== null && typeof source === "object") || typeof source === "function") {
    return (source as StickerRecord)[key];
  }
  return undefined;
}

function firstPresent(...values: unknown[]): unknown {
  return values.find((value) => value !== undefined && value !== null && String(value).trim() !== "");
}

export function normalizeStickerDraftPayload(value: unknown = {}): StickerDraftPayload {
  const source = isRecord(value) ? value : {};
  const uploadedImages = firstPresent(fieldOf(source, "uploadedImages"), fieldOf(source, "uploaded_images"));
  return {
    autoGenerateImages: Boolean(
      firstPresent(fieldOf(source, "autoGenerateImages"), fieldOf(source, "auto_generate_images"))
    ),
    captionWords: firstPresent(fieldOf(source, "captionWords"), fieldOf(source, "caption_words")) as
      | number
      | string
      | undefined,
    commandId: firstPresent(fieldOf(source, "commandId"), fieldOf(source, "command_id")) as string | number | null,
    contentItemId: firstPresent(fieldOf(source, "contentItemId"), fieldOf(source, "content_item_id")) as
      | string
      | number
      | null,
    hotspotId: firstPresent(fieldOf(source, "hotspotId"), fieldOf(source, "hotspot_id")) as string | number | null,
    hotspotSummary: firstPresent(fieldOf(source, "hotspotSummary"), fieldOf(source, "hotspot_summary")),
    hotspotTitle: firstPresent(fieldOf(source, "hotspotTitle"), fieldOf(source, "hotspot_title")),
    imageCount: firstPresent(fieldOf(source, "imageCount"), fieldOf(source, "image_count")) as
      | number
      | string
      | undefined,
    imageHeight:
      Number(firstPresent(fieldOf(source, "imageHeight"), fieldOf(source, "image_height")) || 0) || undefined,
    imagePoints: firstPresent(fieldOf(source, "imagePoints"), fieldOf(source, "image_points")),
    imageTitle: firstPresent(fieldOf(source, "imageTitle"), fieldOf(source, "image_title")),
    imageWidth: Number(firstPresent(fieldOf(source, "imageWidth"), fieldOf(source, "image_width")) || 0) || undefined,
    keyPoints: firstPresent(fieldOf(source, "keyPoints"), fieldOf(source, "key_points")),
    linkSummary: firstPresent(fieldOf(source, "linkSummary"), fieldOf(source, "link_summary")),
    linkTitle: firstPresent(fieldOf(source, "linkTitle"), fieldOf(source, "link_title")),
    pendingPlan: Boolean(firstPresent(fieldOf(source, "pendingPlan"), fieldOf(source, "pending_plan"))),
    publishPackageId: firstPresent(fieldOf(source, "publishPackageId"), fieldOf(source, "publish_package_id")) as
      | string
      | number
      | null,
    ratio: String(firstPresent(fieldOf(source, "ratio")) || ""),
    sizeLabel: String(firstPresent(fieldOf(source, "sizeLabel"), fieldOf(source, "size_label")) || ""),
    sourceContentItemId: firstPresent(
      fieldOf(source, "sourceContentItemId"),
      fieldOf(source, "source_content_item_id")
    ) as string | number | null,
    sourceType: String(firstPresent(fieldOf(source, "sourceType"), fieldOf(source, "source_type")) || ""),
    sourceUrl: firstPresent(fieldOf(source, "sourceUrl"), fieldOf(source, "source_url")),
    tags: fieldOf(source, "tags"),
    uploadText: firstPresent(fieldOf(source, "uploadText"), fieldOf(source, "upload_text")),
    uploadTitle: firstPresent(fieldOf(source, "uploadTitle"), fieldOf(source, "upload_title")),
    uploadedImages: Array.isArray(uploadedImages) ? uploadedImages : undefined,
  };
}

export function toRawStickerDraftPayload(payload: StickerDraftPayload | null | undefined): StickerRecord {
  const source = payload || {};
  return {
    auto_generate_images: source.autoGenerateImages,
    caption_words: Number(source.captionWords || 0) || undefined,
    commandId: source.commandId || undefined,
    contentItemId: source.contentItemId || undefined,
    hotspot_id: source.hotspotId || undefined,
    hotspot_summary: source.hotspotSummary,
    hotspot_title: source.hotspotTitle,
    image_count: Number(source.imageCount || 0) || undefined,
    image_height: source.imageHeight,
    image_points: source.imagePoints,
    image_title: source.imageTitle,
    image_width: source.imageWidth,
    key_points: source.keyPoints,
    link_summary: source.linkSummary,
    link_title: source.linkTitle,
    pending_plan: source.pendingPlan,
    publishPackageId: source.publishPackageId || undefined,
    ratio: source.ratio,
    size_label: source.sizeLabel,
    sourceContentItemId: source.sourceContentItemId || undefined,
    source_type: source.sourceType,
    source_url: source.sourceUrl,
    tags: source.tags,
    upload_text: source.uploadText,
    upload_title: source.uploadTitle,
    uploaded_images: source.uploadedImages,
  };
}

export function saveStickerDraft(
  plan: unknown,
  payload: unknown = {},
  planCommandRequest?: StickerPlanCommandRequest
): string {
  const id = `draft-${Date.now()}-${Math.random().toString(16).slice(2, 8)}`;
  const normalizedPayload = normalizeStickerDraftPayload(payload);
  const draft = {
    id,
    plan: normalizePlan(cloneJson(plan), {
      fallbackRatio: normalizedPayload.ratio,
      sourceType: normalizedPayload.sourceType,
    }),
    payload: cloneJson(normalizedPayload),
    ...(planCommandRequest ? { planCommandRequest } : {}),
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString(),
  };
  setStudioStorageJson(draftStorageKey(id), draft);
  return id;
}

export function loadStickerDraft(id: unknown): StickerDraftRecord | null {
  if (!id) return null;
  try {
    const draft = getStudioStorageJson(draftStorageKey(id));
    if (!isRecord(draft)) return null;
    const payload = normalizeStickerDraftPayload(draft["payload"]);
    return {
      ...(draft as StickerDraftRecord),
      plan: normalizePlan(cloneJson(draft["plan"]), {
        fallbackRatio: payload.ratio,
        sourceType: payload.sourceType,
      }),
      payload,
    };
  } catch (error) {
    return null;
  }
}

export function updateStickerDraft(id: unknown, patch: unknown): StickerDraftRecord | null {
  const current = loadStickerDraft(id);
  if (!current) return null;
  const clonedPatch = cloneJson(patch);
  const nextPayload = Object.prototype.hasOwnProperty.call(clonedPatch, "payload")
    ? normalizeStickerDraftPayload(clonedPatch["payload"])
    : current.payload || normalizeStickerDraftPayload();
  const next = {
    ...current,
    ...clonedPatch,
    plan: Object.prototype.hasOwnProperty.call(clonedPatch, "plan")
      ? normalizePlan(cloneJson(clonedPatch["plan"]), {
          fallbackRatio: nextPayload.ratio,
          sourceType: nextPayload.sourceType,
        })
      : current.plan,
    payload: nextPayload,
    updatedAt: new Date().toISOString(),
  };
  setStudioStorageJson(draftStorageKey(id), next);
  return next;
}

export function listStickerDrafts(): StickerDraftRecord[] {
  const drafts: StickerDraftRecord[] = [];
  for (const key of listStudioStorageKeys(STORAGE_PREFIX)) {
    try {
      const draft = getStudioStorageJson(key);
      if (isRecord(draft) && draft["id"] && draft["plan"]) {
        const payload = normalizeStickerDraftPayload(draft["payload"]);
        drafts.push({
          ...(draft as StickerDraftRecord),
          plan: normalizePlan(cloneJson(draft["plan"]), {
            fallbackRatio: payload.ratio,
            sourceType: payload.sourceType,
          }),
          payload,
        });
      }
    } catch {
      // Ignore broken local drafts so one stale item does not block the works page.
    }
  }
  return drafts.sort((left, right) => String(right.updatedAt || "").localeCompare(String(left.updatedAt || "")));
}

export function deleteStickerDraft(id: unknown): void {
  if (!id) return;
  removeStudioStorageItem(draftStorageKey(id));
}
