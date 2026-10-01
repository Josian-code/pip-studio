import {
  DEFAULT_STICKER_IMAGE_HEIGHT,
  DEFAULT_STICKER_IMAGE_WIDTH,
  DEFAULT_STICKER_RATIO,
  MAX_STICKER_IMAGE_SIZE,
  MIN_STICKER_IMAGE_SIZE,
} from "../config";
import type { StickerImage, StickerPlan, StickerRecord } from "../types";

export interface StickerImageSize {
  width: number;
  height: number;
}

function fieldOf(source: unknown, key: string): unknown {
  if ((source !== null && typeof source === "object") || typeof source === "function") {
    return (source as StickerRecord)[key];
  }
  return undefined;
}

function firstField(source: unknown, ...keys: string[]): unknown {
  for (const key of keys) {
    const value = fieldOf(source, key);
    if (value !== undefined && value !== null && String(value).trim() !== "") {
      return value;
    }
  }
  return undefined;
}

export function normalizeTags(value: unknown): string[] {
  const raw = Array.isArray(value) ? value.join(" ") : String(value || "");
  return raw
    .split(/[\s,，#]+/)
    .map((item) => item.trim())
    .filter(Boolean)
    .slice(0, 6)
    .map((item) => `#${item.replace(/^#/, "")}`);
}

export function extractTagsFromText(value: unknown): string[] {
  return normalizeTags((String(value || "").match(/#[\w\u4e00-\u9fff][\w\u4e00-\u9fff-]{0,31}/g) || []).join(" "));
}

export function stripCaptionTags(value: unknown): string {
  return String(value || "")
    .split("\n")
    .map((line) => {
      const stripped = line.trim();
      if (!stripped) return "";
      const withoutTags = stripped
        .replace(/(^|\s)#[\w\u4e00-\u9fff][\w\u4e00-\u9fff-]{0,31}/g, " ")
        .replace(/[ \t]{2,}/g, " ")
        .replace(/^[\s,，、；;]+|[\s,，、；;]+$/g, "")
        .trim();
      if (withoutTags) return withoutTags;
      return /#[\w\u4e00-\u9fff]/.test(stripped) ? "" : stripped;
    })
    .join("\n")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
}

export function mergeTags(...items: unknown[]): string {
  return normalizeTags(items.flat().join(" ")).join(" ");
}

export function clampStickerSize(value: unknown, fallback: number): number {
  const parsed = Number.parseInt(String(value || ""), 10);
  if (!Number.isFinite(parsed)) return fallback;
  return Math.max(MIN_STICKER_IMAGE_SIZE, Math.min(MAX_STICKER_IMAGE_SIZE, parsed));
}

export function stickerSizeFromRatio(value: unknown): StickerImageSize {
  const raw = String(value || "")
    .trim()
    .toLowerCase()
    .replace("×", "x");
  if (raw === "1242:1660") return { width: DEFAULT_STICKER_IMAGE_WIDTH, height: DEFAULT_STICKER_IMAGE_HEIGHT };
  const separator = raw.includes(":") ? ":" : raw.includes("x") ? "x" : "";
  if (!separator) return { width: DEFAULT_STICKER_IMAGE_WIDTH, height: DEFAULT_STICKER_IMAGE_HEIGHT };
  const [rawWidth, rawHeight] = raw.split(separator, 2);
  return {
    width: clampStickerSize(rawWidth, DEFAULT_STICKER_IMAGE_WIDTH),
    height: clampStickerSize(rawHeight, DEFAULT_STICKER_IMAGE_HEIGHT),
  };
}

export function normalizeStickerRatio(value: unknown): string {
  const { width, height } = stickerSizeFromRatio(value);
  return `${width}:${height}`;
}

export function stickerSizeLabel(value: unknown): string {
  const { width, height } = stickerSizeFromRatio(value);
  return `${width}x${height}`;
}

export function normalizeTitleCandidates(items: unknown, currentTitle: unknown = ""): string[] {
  const baseTitle = String(currentTitle || "未命名公众号贴图").trim() || "未命名公众号贴图";
  const rawItems = Array.isArray(items) ? items : [];
  const fallback = [
    baseTitle,
    `${baseTitle}，真正值得看的是这点`,
    `一组图看懂：${baseTitle}`,
    `别只看热闹，${baseTitle}背后有个信号`,
    `${baseTitle}，普通人该关注什么`,
  ];
  const candidates: string[] = [];
  for (const item of [...rawItems, ...fallback]) {
    const candidate = String(item || "")
      .replace(/\s+/g, " ")
      .trim();
    if (candidate && !candidates.includes(candidate)) {
      candidates.push(candidate);
    }
    if (candidates.length >= 5) break;
  }
  while (candidates.length < 5) {
    candidates.push(`${baseTitle} ${candidates.length + 1}`.trim());
  }
  return candidates.slice(0, 5);
}

export function composeTextPrompt(rawPlan: unknown = {}, title: unknown = ""): string {
  const topic = String(title || fieldOf(rawPlan, "title") || "未命名公众号贴图").trim() || "未命名公众号贴图";
  const goal = String(
    firstField(rawPlan, "communicationGoal", "communication_goal", "messageGoal", "message_goal") ||
      `用几张信息图片讲清楚“${topic}”。`
  ).trim();
  const takeaway = String(
    firstField(rawPlan, "readerTakeaway", "reader_takeaway", "takeaway") || "让读者看完能理解重点，并愿意收藏。"
  ).trim();
  const rawImages = fieldOf(rawPlan, "images");
  const images = Array.isArray(rawImages) ? rawImages : [];
  const points = images
    .map((item) =>
      String(firstField(item, "contentGoal", "content_goal", "imageCopy", "image_copy", "title") || "").trim()
    )
    .filter(Boolean)
    .slice(0, 5)
    .join("；");
  return [
    "请为这条公众号贴图生成图片下方配文。",
    `标题方向：《${topic}》。`,
    `整组想传达：${goal}。`,
    `读者收获：${takeaway}。`,
    `需要覆盖的要点：${points || "结合每张图片的信息点自然补充背景和判断"}。`,
    "写法要求：像社交平台真实作者，不要公众号长文腔，不要复述每张图里的全部文字；补充背景、态度、风险或行动建议，让用户愿意收藏或转发。",
  ].join("");
}

export function isChinesePrompt(value: unknown): boolean {
  const text = String(value || "").trim();
  if (!text) return false;
  const nonSpaceCount = (text.match(/\S/g) || []).length || 1;
  const chineseCount = (text.match(/[\u4e00-\u9fff]/g) || []).length;
  return chineseCount >= 20 && chineseCount / nonSpaceCount >= 0.12;
}

export function composeChinesePrompt(
  item: unknown,
  index: number,
  topic: unknown,
  ratio: unknown = DEFAULT_STICKER_RATIO
): string {
  const order = Number(fieldOf(item, "order") || index + 1);
  const role = fieldOf(item, "role") || `第 ${order} 张`;
  const title = fieldOf(item, "title") || role;
  const goal = firstField(item, "contentGoal", "content_goal") || title;
  const imageCopy = firstField(item, "imageCopy", "image_copy") || title;
  const layout = fieldOf(item, "layout") || "手机竖屏信息卡，上方大标题，中间主视觉，下方短要点";
  return [
    `生成一张公众号贴图信息图片，固定尺寸 ${stickerSizeLabel(ratio)} 像素，比例 ${normalizeStickerRatio(ratio)}。`,
    `整组主题《${topic || "公众号贴图"}》，这是第 ${order} 张，作用是“${role}”。`,
    `图片名称：“${title}”。`,
    `信息目标：${goal}。`,
    `图中文字必须是中文：主标题“${imageCopy}”，下方最多三条短要点，每条不超过14个中文字。`,
    `版式结构：${layout}。`,
    "画面要用图形、场景、箭头、卡片、对比关系把信息讲清楚，重点是信息表达，不是氛围插画。",
    "标题、主体和关键图表必须完整显示，四周保留安全边距，不要贴边，不要裁切文字或主体。",
    "不要英文提示词，不要英文大段文字，不要水印、二维码、界面截图、密集文字、廉价海报感。",
  ].join("");
}

export function normalizeImage(
  item: unknown,
  index: number,
  topic: unknown,
  planRatio: unknown = DEFAULT_STICKER_RATIO
): StickerImage {
  const originalRequest = fieldOf(item, "imageCommandRequest");
  const ratio = normalizeStickerRatio(
    (originalRequest ? fieldOf(item, "ratio") : planRatio) || fieldOf(item, "ratio") || DEFAULT_STICKER_RATIO
  );
  const prompt = originalRequest
    ? String(fieldOf(item, "prompt") || "")
    : isChinesePrompt(fieldOf(item, "prompt"))
    ? fieldOf(item, "prompt")
    : composeChinesePrompt(item, index, topic, ratio);
  return {
    id: (fieldOf(item, "id") || `img-${index + 1}-${Date.now()}`) as string,
    order: Number(fieldOf(item, "order") || index + 1),
    role: (fieldOf(item, "role") || `第 ${index + 1} 张`) as string,
    title: (fieldOf(item, "title") || "") as string,
    contentGoal: (firstField(item, "contentGoal", "content_goal") || "") as string,
    imageCopy: (firstField(item, "imageCopy", "image_copy") || "") as string,
    layout: (fieldOf(item, "layout") || "") as string,
    prompt: prompt as string,
    notes: (fieldOf(item, "notes") || "") as string,
    ratio,
    url: (fieldOf(item, "url") || "") as string,
    name: (fieldOf(item, "name") || "") as string,
    mediaAssetId: fieldOf(item, "mediaAssetId") as string | number | null | undefined,
    imageCommandRequest: originalRequest as StickerImage["imageCommandRequest"],
  };
}

export function normalizePlan(rawPlan: unknown = {}, context: unknown = {}): StickerPlan {
  const rawImages = fieldOf(rawPlan, "images");
  const images = Array.isArray(rawImages) ? rawImages : [];
  const title = fieldOf(rawPlan, "title") || "未命名公众号贴图";
  const ratio = normalizeStickerRatio(
    fieldOf(rawPlan, "ratio") || fieldOf(context, "fallbackRatio") || DEFAULT_STICKER_RATIO
  );
  const rawTags = fieldOf(rawPlan, "tags");
  const rawThinking = fieldOf(rawPlan, "thinking");
  return {
    sourceType: (firstField(rawPlan, "sourceType", "source_type") ||
      fieldOf(context, "sourceType") ||
      "hotspot") as string,
    ratio,
    title: title as string,
    titleCandidates: normalizeTitleCandidates(
      firstField(rawPlan, "titleCandidates", "title_candidates", "headlineCandidates", "headline_candidates", "titles"),
      title
    ),
    textPrompt: String(
      firstField(
        rawPlan,
        "textPrompt",
        "text_prompt",
        "captionPrompt",
        "caption_prompt",
        "copyPrompt",
        "copy_prompt"
      ) || composeTextPrompt(rawPlan, title)
    ),
    communicationGoal:
      firstField(rawPlan, "communicationGoal", "communication_goal", "messageGoal", "message_goal") || "",
    readerTakeaway: firstField(rawPlan, "readerTakeaway", "reader_takeaway", "takeaway") || "",
    caption: stripCaptionTags(fieldOf(rawPlan, "caption") || ""),
    tags: Array.isArray(rawTags) ? rawTags : [],
    thinking: Array.isArray(rawThinking) ? rawThinking : [],
    images: images.map((item, index) => normalizeImage(item, index, title, ratio)),
    usedModel: Boolean(firstField(rawPlan, "usedModel", "used_model")),
  };
}
