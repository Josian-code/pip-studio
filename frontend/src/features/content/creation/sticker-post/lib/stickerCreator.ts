import { STICKER_CREATOR_SOURCE_TYPES } from "../config";
import type {
  StickerCreatorForm,
  StickerDefaults,
  StickerHotspot,
  StickerPlan,
  StickerPlanPayload,
  StickerRecord,
  StickerSizeSelection,
  UploadedStickerImage,
} from "../types";

interface StickerPlanPayloadOptions {
  defaults?: Partial<StickerDefaults> | StickerRecord | undefined;
  form: StickerCreatorForm;
  selectedHotspot?: StickerHotspot | null | undefined;
  selectedStickerSize: StickerSizeSelection;
  sourceReference?: StickerRecord | null | undefined;
  uploadedImages?: UploadedStickerImage[] | undefined;
}

function fieldOf(source: unknown, key: string): unknown {
  if ((source !== null && typeof source === "object") || typeof source === "function") {
    return (source as StickerRecord)[key];
  }
  return undefined;
}

function scalar(value: unknown): unknown {
  return Array.isArray(value) ? value[0] : value;
}

function firstPresent(...values: unknown[]): unknown {
  return values.map(scalar).find((value) => value !== undefined && value !== null && String(value).trim() !== "");
}

/** 冻结旧规划的数据库 ID 不经 JS Number 降精度；不可信的旧数字必须人工核对。 */
export function frozenStickerPlanId(value: unknown): string | null {
  if (value === null || value === undefined) return null;
  const text = typeof value === "string" ? value
    : typeof value === "number" && Number.isSafeInteger(value) ? String(value) : "";
  if (!/^[1-9]\d{0,18}$/.test(text) || BigInt(text) > 9223372036854775807n)
    throw new Error("原作品标识无法无损核对，请保留原请求并人工核对");
  return text;
}

export function compactQuery(query: unknown = {}): StickerRecord {
  return Object.fromEntries(
    Object.entries((query || {}) as StickerRecord)
      .map(([key, value]) => [key, Array.isArray(value) ? value[0] : value])
      .filter(([, value]) => value !== undefined && value !== null && String(value).trim() !== "")
  );
}

export function normalizeCreatorSourceType(value: unknown): string {
  const nextValue = String(value || "").trim();
  return STICKER_CREATOR_SOURCE_TYPES.includes(nextValue) ? nextValue : "hotspot";
}

export function buildStickerSourceReference(source: unknown = {}): StickerRecord {
  return compactQuery({
    sourceContentItemId: firstPresent(fieldOf(source, "sourceContentItemId")),
  });
}

export function buildHotspotSelectOptions(hotspots: StickerHotspot[] = []): StickerRecord[] {
  return hotspots.map((item) => ({
    label: [item.displayTitle || item.translatedTitle || item.title, item.source].filter(Boolean).join(" · "),
    value: String(item.id || item.title),
  }));
}

export function findHotspotByValue(hotspots: StickerHotspot[] = [], value: unknown): StickerHotspot | null {
  const needle = String(value || "").trim();
  if (!needle) return null;
  return (
    (hotspots.find((item) =>
      [
        fieldOf(item, "id"),
        fieldOf(item, "title"),
        fieldOf(item, "displayTitle"),
        fieldOf(item, "translatedTitle"),
      ].some((candidate) => String(candidate || "").trim() === needle)
    ) as StickerHotspot | undefined) || null
  );
}

export function mergeUniqueHotspots<T>(existing: T[] = [], items: T[] = []): T[] {
  const merged = [...existing];
  const seen = new Set(
    merged.map((item) => String(fieldOf(item, "id") || fieldOf(item, "title") || fieldOf(item, "displayTitle") || ""))
  );
  for (const item of items) {
    const key = String(fieldOf(item, "id") || fieldOf(item, "title") || fieldOf(item, "displayTitle") || "");
    if (!key || seen.has(key)) continue;
    seen.add(key);
    merged.push(item);
  }
  return merged;
}

export function buildArticleCreatorQuery(
  routeQuery: unknown,
  form: StickerCreatorForm,
  selectedHotspot?: StickerHotspot | null
): StickerRecord {
  const query = buildStickerSourceReference(routeQuery);
  query["sourceType"] = form["sourceType"];
  if (form.sourceType === "hotspot") {
    query["hotspotId"] = selectedHotspot?.id || form["hotspotId"];
    query["hotspot"] =
      selectedHotspot?.displayTitle || selectedHotspot?.translatedTitle || selectedHotspot?.title || form.hotspotId;
  } else if (form.sourceType === "title") {
    query["title"] = form.imageTitle;
    query["keyPoints"] = form.imagePoints;
  } else if (form.sourceType === "link") {
    query["sourceUrl"] = form["sourceUrl"];
    query["title"] = form.linkTitle;
    query["summary"] = form.linkSummary;
  }
  return compactQuery(query);
}

export function buildStickerPlanPayload({
  form,
  selectedHotspot,
  selectedStickerSize,
  sourceReference = null,
  uploadedImages = [],
  defaults = {},
}: StickerPlanPayloadOptions): StickerPlanPayload {
  return {
    sourceType: form.sourceType,
    hotspotTitle: selectedHotspot?.displayTitle || selectedHotspot?.title || "",
    hotspotSummary: selectedHotspot?.summary || "",
    tags: selectedHotspot?.tags || [],
    sourceUrl: form.sourceUrl,
    linkTitle: form.linkTitle,
    linkSummary: form.linkSummary,
    imageTitle: form.imageTitle,
    imagePoints: form.imagePoints,
    uploadTitle: form.uploadTitle,
    uploadText: form.uploadText,
    keyPoints: form.keyPoints,
    ratio: selectedStickerSize.ratio,
    imageWidth: selectedStickerSize.width,
    imageHeight: selectedStickerSize.height,
    sizeLabel: selectedStickerSize.label,
    imageCount:
      form.sourceType === "upload"
        ? Math.max(1, Math.min(uploadedImages.length, 9))
        : Number(form.imageCount || defaults.imageCount || 3),
    captionWords: Number(form.captionWords || defaults.captionWords || 120),
    uploadedImages,
    ...buildStickerSourceReference(sourceReference),
  };
}

export function draftTitleFromPayload(payload: StickerPlanPayload): unknown {
  const sourceType = normalizeCreatorSourceType(firstPresent(payload.sourceType, fieldOf(payload, "source_type")));
  if (sourceType === "hotspot") {
    return firstPresent(payload.hotspotTitle, fieldOf(payload, "hotspot_title")) || "热点公众号贴图";
  }
  if (sourceType === "title") {
    return (
      firstPresent(
        payload.imageTitle,
        fieldOf(payload, "image_title"),
        payload.imagePoints,
        fieldOf(payload, "image_points")
      ) || "主题公众号贴图"
    );
  }
  if (sourceType === "link") {
    return (
      firstPresent(
        payload.linkTitle,
        fieldOf(payload, "link_title"),
        payload.sourceUrl,
        fieldOf(payload, "source_url")
      ) || "链接公众号贴图"
    );
  }
  return firstPresent(payload.uploadTitle, fieldOf(payload, "upload_title")) || "全新公众号贴图";
}

export function buildPendingStickerPlan(payload: StickerPlanPayload): StickerPlan {
  const sourceType = normalizeCreatorSourceType(firstPresent(payload.sourceType, fieldOf(payload, "source_type")));
  const title = draftTitleFromPayload(payload);
  return {
    sourceType,
    ratio: payload.ratio as string,
    title: title as string,
    titleCandidates: [title as string],
    textPrompt: "",
    communicationGoal: "正在分析素材，生成公众号贴图内容规划和每张图的中文生图提示词。",
    readerTakeaway: "规划完成后会自动进入图片生成，你可以继续修改图片提示词和配文。",
    caption: "",
    tags: Array.isArray(payload.tags) ? payload.tags : [],
    thinking: ["识别素材重点", "拆分图片顺序", "生成中文生图提示词"],
    images: [],
    usedModel: false,
  };
}
