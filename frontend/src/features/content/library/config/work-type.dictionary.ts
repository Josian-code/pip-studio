import { normalizePlatformKey, platformEntries } from "@/entities/platform";
import type { PlatformEntry } from "@/entities/platform";
import type { DraftWorkItem, WorksCategoryKey } from "../types";

export type WorkTypeKey = "social" | "article" | "image" | "video" | "music";
export type SocialWorkCreationTypeKey = "all" | "article" | "sticker" | "oral" | "video";
export type WorkPreviewTypeKey = "article" | "image" | "video" | "music";

export interface WorkTypeDefinition {
  key: WorkTypeKey;
  label: string;
  categoryKey: WorksCategoryKey;
  previewType: WorkPreviewTypeKey;
}

export interface SocialWorkCreationTypeDefinition {
  key: SocialWorkCreationTypeKey;
  label: string;
  previewType: WorkPreviewTypeKey;
}

export interface WorkPublishTargetCandidate {
  platformKey: string;
  creationType: Exclude<SocialWorkCreationTypeKey, "all">;
  preferred?: boolean | undefined;
}

interface WorkTypeRecord {
  [key: string]: unknown;
}

const WORK_TYPE_KEY_ALIASES: Record<string, WorkTypeKey> = {
  article: "article",
  articles: "article",
  text: "article",
  graphic: "article",
  graphics: "article",
  image: "image",
  images: "image",
  picture: "image",
  photo: "image",
  poster: "image",
  video: "video",
  videos: "video",
  music: "music",
  audio: "music",
  sound: "music",
  social: "social",
  "social-media": "social",
  socialmedia: "social",
  sticker: "social",
  "sticker-post": "social",
  stickerpost: "social",
};

const WORK_TYPE_CN_ALIASES: Array<{ keyword: string; key: WorkTypeKey }> = [
  { keyword: "社交媒体", key: "social" },
  { keyword: "贴图", key: "social" },
  { keyword: "图文", key: "article" },
  { keyword: "文章", key: "article" },
  { keyword: "推文", key: "article" },
  { keyword: "生图", key: "image" },
  { keyword: "图片", key: "image" },
  { keyword: "配图", key: "image" },
  { keyword: "视频", key: "video" },
  { keyword: "口播", key: "video" },
  { keyword: "音乐", key: "music" },
  { keyword: "音频", key: "music" },
];

const SOCIAL_CREATION_KEY_ALIASES: Record<string, SocialWorkCreationTypeKey> = {
  all: "all",
  article: "article",
  articles: "article",
  text: "article",
  graphic: "article",
  graphics: "article",
  sticker: "sticker",
  "sticker-post": "sticker",
  stickerpost: "sticker",
  oral: "oral",
  speech: "oral",
  script: "oral",
  video: "video",
  videos: "video",
};

const SOCIAL_CREATION_CN_ALIASES: Array<{ keyword: string; key: SocialWorkCreationTypeKey }> = [
  { keyword: "全部", key: "all" },
  { keyword: "贴图", key: "sticker" },
  { keyword: "图文", key: "article" },
  { keyword: "文章", key: "article" },
  { keyword: "推文", key: "article" },
  { keyword: "口播", key: "oral" },
  { keyword: "视频", key: "video" },
];

/**
 * 新建作品顶层类型字典。作品库、筛选和创作启动器都应使用这组业务文案。
 */
export const workTypeDefinitions: Record<WorkTypeKey, WorkTypeDefinition> = {
  social: {
    key: "social",
    label: "社交媒体",
    categoryKey: "social",
    previewType: "article",
  },
  article: {
    key: "article",
    label: "图文",
    categoryKey: "article",
    previewType: "article",
  },
  image: {
    key: "image",
    label: "生图",
    categoryKey: "image",
    previewType: "image",
  },
  video: {
    key: "video",
    label: "视频",
    categoryKey: "video",
    previewType: "video",
  },
  music: {
    key: "music",
    label: "音乐",
    categoryKey: "music",
    previewType: "music",
  },
};

/**
 * 社交媒体内的创作类型字典。卡片展示时与平台组合为“平台/创作类型”。
 */
export const socialWorkCreationTypeDefinitions: Record<
  SocialWorkCreationTypeKey,
  SocialWorkCreationTypeDefinition
> = {
  all: {
    key: "all",
    label: "全部",
    previewType: "article",
  },
  article: {
    key: "article",
    label: "图文",
    previewType: "article",
  },
  sticker: {
    key: "sticker",
    label: "贴图",
    previewType: "image",
  },
  oral: {
    key: "oral",
    label: "口播",
    previewType: "video",
  },
  video: {
    key: "video",
    label: "视频",
    previewType: "video",
  },
};

export const workTypeOptions = [
  workTypeDefinitions.social,
  workTypeDefinitions.article,
  workTypeDefinitions.image,
  workTypeDefinitions.video,
  workTypeDefinitions.music,
] as const;

export const socialWorkCreationTypeOptions = [
  socialWorkCreationTypeDefinitions.all,
  socialWorkCreationTypeDefinitions.article,
  socialWorkCreationTypeDefinitions.sticker,
  socialWorkCreationTypeDefinitions.oral,
  socialWorkCreationTypeDefinitions.video,
] as const;

const socialContentTypeAllKeys: SocialWorkCreationTypeKey[] = ["all", "article", "sticker", "oral", "video"];
const socialContentTypeArticleKeys: SocialWorkCreationTypeKey[] = ["all", "article"];
const socialContentTypeArticleVideoKeys: SocialWorkCreationTypeKey[] = ["all", "article", "video"];
const socialContentTypeVideoKeys: SocialWorkCreationTypeKey[] = ["all", "oral", "video"];

/**
 * 平台与社交媒体创作类型的支持关系。当前只影响前端筛选和展示，不替代后端平台能力事实。
 */
export const platformSocialCreationTypeKeys: Record<string, SocialWorkCreationTypeKey[]> = {
  "wechat-official": socialContentTypeAllKeys,
  xiaohongshu: socialContentTypeArticleVideoKeys,
  douyin: socialContentTypeVideoKeys,
  kuaishou: socialContentTypeVideoKeys,
  shipinhao: socialContentTypeVideoKeys,
  bilibili: socialContentTypeVideoKeys,
  baijia: socialContentTypeArticleKeys,
  toutiao: socialContentTypeArticleVideoKeys,
  weibo: socialContentTypeArticleVideoKeys,
  zhihu: socialContentTypeArticleKeys,
  sohu: socialContentTypeArticleKeys,
  yidian: socialContentTypeArticleKeys,
  dayu: socialContentTypeArticleKeys,
  netease: socialContentTypeArticleKeys,
  iqiyi: socialContentTypeVideoKeys,
  weishi: socialContentTypeVideoKeys,
  "sohu-video": socialContentTypeVideoKeys,
  pipixia: socialContentTypeVideoKeys,
  "qq-video": socialContentTypeVideoKeys,
  duoduo: socialContentTypeVideoKeys,
  meipai: socialContentTypeVideoKeys,
  acfun: socialContentTypeVideoKeys,
  kuaichuan: socialContentTypeArticleKeys,
  xueqiu: socialContentTypeArticleKeys,
  feng: socialContentTypeArticleKeys,
  dewu: socialContentTypeArticleVideoKeys,
  meiyou: socialContentTypeArticleKeys,
  douban: socialContentTypeArticleKeys,
  csdn: socialContentTypeArticleKeys,
  jianshu: socialContentTypeArticleKeys,
  chejia: socialContentTypeArticleKeys,
  "xiaohongshu-shop": socialContentTypeArticleVideoKeys,
  yiche: socialContentTypeArticleKeys,
  tiktok: socialContentTypeVideoKeys,
  youtube: socialContentTypeVideoKeys,
  facebook: socialContentTypeArticleVideoKeys,
  instagram: socialContentTypeArticleVideoKeys,
  other: socialContentTypeAllKeys,
};

const genericWorkPublishTargetRules: Record<Exclude<WorkTypeKey, "social">, WorkPublishTargetCandidate[]> = {
  article: [
    { platformKey: "wechat-official", creationType: "article", preferred: true },
    { platformKey: "baijia", creationType: "article" },
    { platformKey: "toutiao", creationType: "article" },
    { platformKey: "xiaohongshu", creationType: "article" },
    { platformKey: "zhihu", creationType: "article" },
    { platformKey: "weibo", creationType: "article" },
  ],
  image: [
    { platformKey: "wechat-official", creationType: "sticker", preferred: true },
    { platformKey: "wechat-official", creationType: "article" },
    { platformKey: "xiaohongshu", creationType: "article" },
    { platformKey: "instagram", creationType: "article" },
    { platformKey: "weibo", creationType: "article" },
  ],
  video: [
    { platformKey: "douyin", creationType: "video", preferred: true },
    { platformKey: "shipinhao", creationType: "video" },
    { platformKey: "bilibili", creationType: "video" },
    { platformKey: "xiaohongshu", creationType: "video" },
    { platformKey: "kuaishou", creationType: "video" },
  ],
  music: [
    { platformKey: "douyin", creationType: "video", preferred: true },
    { platformKey: "shipinhao", creationType: "video" },
    { platformKey: "bilibili", creationType: "video" },
    { platformKey: "kuaishou", creationType: "video" },
  ],
};

const fallbackPlatformEntry: PlatformEntry = {
  key: "wechat-official",
  label: "微信公众号",
  mark: "微",
  tone: "wechat",
  description: "默认社交媒体平台",
};

export function isWorkTypeKey(value: unknown): value is WorkTypeKey {
  return typeof value === "string" && Object.prototype.hasOwnProperty.call(workTypeDefinitions, value);
}

export function isSocialWorkCreationTypeKey(value: unknown): value is SocialWorkCreationTypeKey {
  return typeof value === "string" && Object.prototype.hasOwnProperty.call(socialWorkCreationTypeDefinitions, value);
}

export function workTypeLabel(key: WorkTypeKey): string {
  return workTypeDefinitions[key].label;
}

export function socialWorkCreationTypeLabel(key: SocialWorkCreationTypeKey): string {
  return socialWorkCreationTypeDefinitions[key].label;
}

export function socialCreationOptionsForPlatform(platformKey: string): SocialWorkCreationTypeDefinition[] {
  const keys = platformSocialCreationTypeKeys[normalizePlatformKey(platformKey)] || socialContentTypeArticleKeys;
  const keySet = new Set(keys);
  return socialWorkCreationTypeOptions.filter((item) => keySet.has(item.key));
}

export function publishSocialCreationOptionsForPlatform(platformKey: string): SocialWorkCreationTypeDefinition[] {
  return socialCreationOptionsForPlatform(platformKey).filter((item) => item.key !== "all");
}

export function resolvePublishTargetCandidates(item: DraftWorkItem | undefined): WorkPublishTargetCandidate[] {
  const workType = resolveWorkTypeKey(item);
  if (workType === "social") {
    const platformKey = resolveWorkPlatformKey(item);
    const resolvedCreationType = resolveSocialWorkCreationTypeKey(item);
    const creationType = resolvedCreationType === "all" ? "article" : resolvedCreationType;
    return supportsSocialCreationType(platformKey, creationType)
      ? [{ platformKey, creationType, preferred: true }]
      : [{ platformKey, creationType, preferred: true }];
  }
  return uniquePublishTargetCandidates(genericWorkPublishTargetRules[workType]).filter((candidate) =>
    supportsSocialCreationType(candidate.platformKey, candidate.creationType)
  );
}

export function isSocialWork(item: DraftWorkItem | undefined): boolean {
  return resolveWorkTypeKey(item) === "social";
}

export function isStickerWork(item: DraftWorkItem | undefined): boolean {
  return resolveSocialWorkCreationTypeKey(item) === "sticker";
}

export function resolveWorkTypeKey(item: DraftWorkItem | undefined): WorkTypeKey {
  if (!item) return "article";
  const explicit = firstMappedWorkType(
    item["workType"],
    item["workTypeKey"],
    item["creationType"],
    item["creationTypeKey"],
    item["creationMenuKey"],
    item["type"],
    item["category"]
  );
  if (explicit) return explicit;
  if (containsSocialSignal(item)) return "social";
  const inferred = firstMappedWorkType(
    item["contentKind"],
    item["contentType"],
    item["variantType"],
    item["sourceType"],
    item["sourceTypeLabel"],
    item["bodyType"],
    item["assetType"]
  );
  return inferred || "article";
}

export function resolveWorksCategoryKey(item: DraftWorkItem | undefined): WorksCategoryKey {
  return workTypeDefinitions[resolveWorkTypeKey(item)].categoryKey;
}

export function resolveSocialWorkCreationTypeKey(item: DraftWorkItem | undefined): SocialWorkCreationTypeKey {
  if (!item) return "article";
  const explicit = firstMappedSocialCreationType(
    item["socialCreationType"],
    item["socialContentType"],
    item["platformContentType"],
    item["creationSubtype"],
    item["creationSubtypeKey"],
    item["contentType"],
    item["variantType"],
    item["contentKind"],
    item["sourceType"],
    item["sourceTypeLabel"],
    item["bodyType"],
    item["assetType"]
  );
  return explicit === "all" ? "article" : explicit || "article";
}

export function resolveWorkPreviewType(item: DraftWorkItem | undefined): WorkPreviewTypeKey {
  const workType = resolveWorkTypeKey(item);
  if (workType === "social") {
    return socialWorkCreationTypeDefinitions[resolveSocialWorkCreationTypeKey(item)].previewType;
  }
  return workTypeDefinitions[workType].previewType;
}

export function resolveWorkPlatformKey(item: DraftWorkItem | undefined): string {
  const record = asRecord(item);
  return normalizePlatformKey(
    record["socialPlatformKey"] ||
      record["targetPlatformKey"] ||
      record["platformKey"] ||
      record["platform"] ||
      record["platformCode"] ||
      record["adapterKey"] ||
      "wechat-official"
  );
}

export function resolveWorkPlatformEntry(item: DraftWorkItem | undefined): PlatformEntry {
  const fallback = platformEntries.find((entry) => entry.key === "wechat-official") || platformEntries[0] || fallbackPlatformEntry;
  const key = resolveWorkPlatformKey(item);
  return platformEntries.find((entry) => entry.key === key) || fallback;
}

export function resolveWorkCardTypeLabel(item: DraftWorkItem | undefined): string {
  const workType = resolveWorkTypeKey(item);
  if (workType === "social") {
    return `${resolveWorkPlatformEntry(item).label}/${socialWorkCreationTypeLabel(resolveSocialWorkCreationTypeKey(item))}`;
  }
  return workTypeLabel(workType);
}

function asRecord(value: unknown): WorkTypeRecord {
  return value !== null && typeof value === "object" ? (value as WorkTypeRecord) : {};
}

function supportsSocialCreationType(platformKey: string, creationType: SocialWorkCreationTypeKey): boolean {
  if (creationType === "all") return false;
  const normalizedPlatformKey = normalizePlatformKey(platformKey);
  if (!platformEntries.some((entry) => entry.key === normalizedPlatformKey)) return false;
  const supportedTypes = platformSocialCreationTypeKeys[normalizedPlatformKey] || socialContentTypeArticleKeys;
  return supportedTypes.includes(creationType) || supportedTypes.includes("all");
}

function uniquePublishTargetCandidates(candidates: WorkPublishTargetCandidate[]) {
  const seen = new Set<string>();
  return candidates.filter((candidate) => {
    const key = `${normalizePlatformKey(candidate.platformKey)}:${candidate.creationType}`;
    if (seen.has(key)) return false;
    seen.add(key);
    candidate.platformKey = normalizePlatformKey(candidate.platformKey);
    return true;
  });
}

function normalizeToken(value: unknown): string {
  return String(value || "")
    .trim()
    .toLowerCase()
    .replace(/_/g, "-")
    .replace(/\s+/g, "-");
}

function firstMappedWorkType(...values: unknown[]): WorkTypeKey | "" {
  for (const value of values) {
    const token = normalizeToken(value);
    if (!token) continue;
    const direct = WORK_TYPE_KEY_ALIASES[token];
    if (direct) return direct;
    const cnMatch = WORK_TYPE_CN_ALIASES.find((item) => String(value).includes(item.keyword));
    if (cnMatch) return cnMatch.key;
  }
  return "";
}

function firstMappedSocialCreationType(...values: unknown[]): SocialWorkCreationTypeKey | "" {
  for (const value of values) {
    const token = normalizeToken(value);
    if (!token) continue;
    const direct = SOCIAL_CREATION_KEY_ALIASES[token];
    if (direct) return direct;
    const cnMatch = SOCIAL_CREATION_CN_ALIASES.find((item) => String(value).includes(item.keyword));
    if (cnMatch) return cnMatch.key;
  }
  return "";
}

function containsSocialSignal(item: DraftWorkItem): boolean {
  const record = asRecord(item);
  if (firstMappedSocialCreationType(record["socialCreationType"], record["socialContentType"])) return true;
  if (firstMappedWorkType(record["contentKind"], record["contentType"], record["sourceType"], record["sourceTypeLabel"]) === "social") {
    return true;
  }
  return false;
}
