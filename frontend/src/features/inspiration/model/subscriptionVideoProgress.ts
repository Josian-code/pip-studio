import { getStudioStorageJson, listStudioStorageKeys, removeStudioStorageItem, setStudioStorageJson, studioStorageKey } from "@/shared/lib/storage";
import type { InspirationMedia, InspirationTargetId } from "../api";
import { videoRenditionGroupKey } from "../lib/x-video-renditions";

interface VideoProgress {
  currentTime: number;
  mediaKey: string;
  expiresAt: number;
  volume?: number;
  wasPlaying?: boolean;
  muted?: boolean;
}

const PREFIX = studioStorageKey("subscription-video-progress:");
const TTL = 7 * 24 * 60 * 60 * 1000;
const MAX_ENTRIES = 100;

export function subscriptionVideoProgressKey(workspaceId: InspirationTargetId | null | undefined,
  userId: InspirationTargetId | null | undefined, itemId: InspirationTargetId | undefined, media: InspirationMedia) {
  if (!workspaceId || !userId || !itemId || String(itemId).startsWith("preview-")) return "";
  return PREFIX + JSON.stringify([String(workspaceId), String(userId), String(itemId), videoRenditionGroupKey(media)]);
}

export function clearSubscriptionVideoProgress(key: string) {
  if (!key) return;
  try { removeStudioStorageItem(key); } catch { /* 本机存储不可用时仍可播放。 */ }
}

export function readSubscriptionVideoProgress(key: string) {
  if (!key) return;
  const saved = getStudioStorageJson<VideoProgress>(key);
  if (saved && Number.isFinite(saved.expiresAt) && saved.expiresAt > Date.now() &&
      Number.isFinite(saved.currentTime) && saved.currentTime >= 0 && typeof saved.mediaKey === "string") return saved;
  clearSubscriptionVideoProgress(key);
  return undefined;
}

/** 页面关闭期间到期的记录在下次进入时清理。每条记录独立写入，多个标签页互不覆盖其他视频。 */
export function pruneSubscriptionVideoProgress() {
  try {
    const entries = listStudioStorageKeys(PREFIX).map(key => ({ key, saved: readSubscriptionVideoProgress(key) }))
      .filter(entry => entry.saved).sort((a, b) => b.saved!.expiresAt - a.saved!.expiresAt);
    for (const entry of entries.slice(MAX_ENTRIES)) clearSubscriptionVideoProgress(entry.key);
  } catch { /* 浏览器可能禁用本机存储。 */ }
}

export function rememberSubscriptionVideoProgress(key: string, currentTime: number, mediaKey: string,
  playback: { wasPlaying?: boolean; muted?: boolean; volume?: number | undefined } = {}) {
  if (!key || !Number.isFinite(currentTime) || currentTime < 0) return;
  try {
    const previous = readSubscriptionVideoProgress(key);
    setStudioStorageJson(key, {
      currentTime,
      mediaKey,
      wasPlaying: playback.wasPlaying ?? previous?.wasPlaying ?? false,
      volume: playback.volume ?? previous?.volume,
      muted: playback.muted ?? previous?.muted ?? false,
      expiresAt: Date.now() + TTL,
    });
    const isNew = !previous;
    if (isNew) pruneSubscriptionVideoProgress();
  } catch { /* 存储额度用尽不影响播放器。 */ }
}
