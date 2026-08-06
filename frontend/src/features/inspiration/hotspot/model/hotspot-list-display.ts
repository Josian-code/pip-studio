import type { InspirationIdea } from "@/entities/inspiration";

/** 从热点事实中读取一个可用的数值字段。 */
export function numberFromIdea(item: InspirationIdea, keys: string[]) {
  for (const key of keys) {
    const value = item[key];
    const parsed = Number(value);
    if (Number.isFinite(parsed) && parsed > 0) return parsed;
  }
  return 0;
}

/** 返回统一热度分，列表筛选和展示只使用这一套分数。 */
export function heatScore(item: InspirationIdea) {
  const value = Number(item.heatScore);
  return Number.isFinite(value) && value > 0 ? value : 0;
}

/** 判断原始热度文本是否实际上是时间描述。 */
export function isTimeLikeHeatText(value: unknown) {
  const text = String(value || "").trim().toLowerCase();
  if (!text) return false;
  return /刚刚|分钟前|小时前|天前|今天|昨天|前天|ago|minute|hour|day/.test(text)
    || /^\d{1,2}:\d{2}(:\d{2})?$/.test(text)
    || /^\d{4}[-/年]\d{1,2}[-/月]\d{1,2}/.test(text);
}

function formatSignalNumber(value: number) {
  if (value >= 10000) return `${Math.round(value / 1000) / 10}w`;
  if (value >= 1000) return `${Math.round(value / 100) / 10}k`;
  if (Number.isInteger(value)) return String(value);
  return String(Math.round(value * 10) / 10);
}

export function rankNoFromIdea(item: InspirationIdea) {
  return numberFromIdea(item, ["rankNo", "latestRank", "rank", "ranking"]);
}

export function heatLevel(item: InspirationIdea) {
  const score = heatScore(item);
  if (score >= 80) return "high";
  if (score >= 50) return "medium";
  return "normal";
}

export function heatLabel(item: InspirationIdea) {
  const rawHeatText = String(item.rawHeatText || item["rawHotText"] || "").trim();
  if (rawHeatText && !isTimeLikeHeatText(rawHeatText)) return rawHeatText;
  const rawHeatValue = numberFromIdea(item, ["rawHeatValue", "rawHotValue"]);
  const heatConfidence = Number(item.heatConfidence ?? 0);
  if (rawHeatValue > 0 && heatConfidence >= 0.7 && !isTimeLikeHeatText(rawHeatText)) {
    return formatSignalNumber(rawHeatValue);
  }
  const rankNo = rankNoFromIdea(item);
  if (rankNo > 0) return `#${rankNo}`;
  const score = heatScore(item);
  if (score > 0) return formatSignalNumber(score);
  return "无";
}

export function heatSourceLabel(item: InspirationIdea) {
  const rawHeatText = String(item.rawHeatText || item["rawHotText"] || "").trim();
  const rawHeatValue = numberFromIdea(item, ["rawHeatValue", "rawHotValue"]);
  const heatConfidence = Number(item.heatConfidence ?? 0);
  if (
    (rawHeatText && !isTimeLikeHeatText(rawHeatText))
    || (rawHeatValue > 0 && heatConfidence >= 0.7 && !isTimeLikeHeatText(rawHeatText))
  ) {
    return "原始热度";
  }
  if (rankNoFromIdea(item) > 0) return "来源排名";
  if (heatScore(item) > 0) return "热度分";
  return "暂无";
}

export function typeLabel(key: string) {
  return ({ article: "文章", audio: "音频", image: "图片", video: "视频" } as Record<string, string>)[key]
    || "灵感";
}

export function sourceLabel(item: InspirationIdea) {
  return String(item.channelName || item.platformName || item.sourceHost || item.source || item.regionLabel || "热点来源");
}
