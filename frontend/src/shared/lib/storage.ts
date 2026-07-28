import { STORAGE_KEY_PREFIX } from "@/shared/config";

/**
 * 创建带应用前缀的本地缓存 key。
 */
export function studioStorageKey(key: string): string {
  return `${STORAGE_KEY_PREFIX}${String(key || "").replace(/^:+/, "")}`;
}

/**
 * 创建带业务隔离维度的本地缓存 key。
 */
export function scopedStudioStorageKey(
  key: string,
  scope: {
    accountId?: string | number | null | undefined;
    userId?: string | number | null | undefined;
    workspaceId?: string | number | null | undefined;
  } = {}
): string {
  const parts = [
    scope.workspaceId ? `workspace:${scope.workspaceId}` : "",
    scope.userId ? `user:${scope.userId}` : "",
    scope.accountId ? `account:${scope.accountId}` : "",
    key,
  ].filter(Boolean);
  return studioStorageKey(parts.join(":"));
}

/**
 * 判断浏览器本地缓存是否可用。
 */
export function isStudioStorageAvailable(): boolean {
  try {
    return typeof window !== "undefined" && Boolean(window.localStorage);
  } catch {
    return false;
  }
}

/**
 * 写入本地缓存字符串。调用方仍需保证缓存内容不是后端业务事实。
 */
export function setStudioStorageItem(key: string, value: string): void {
  window.localStorage.setItem(key, value);
}

/**
 * 读取本地缓存字符串。读取失败时返回空字符串，避免浏览器策略阻断页面。
 */
export function getStudioStorageItem(key: string): string {
  try {
    return window.localStorage.getItem(key) || "";
  } catch {
    return "";
  }
}

/**
 * 写入 JSON 本地缓存。调用方仍需保证缓存内容不是后端业务事实。
 */
export function setStudioStorageJson(key: string, value: unknown): void {
  window.localStorage.setItem(key, JSON.stringify(value));
}

/**
 * 读取 JSON 本地缓存。解析失败时返回 null，避免坏缓存阻断页面。
 */
export function getStudioStorageJson<T = unknown>(key: string): T | null {
  try {
    const raw = window.localStorage.getItem(key);
    return raw ? (JSON.parse(raw) as T) : null;
  } catch {
    return null;
  }
}

/**
 * 删除本地缓存 key。
 */
export function removeStudioStorageItem(key: string): void {
  window.localStorage.removeItem(key);
}

/**
 * 判断浏览器会话缓存是否可用。
 */
export function isStudioSessionStorageAvailable(): boolean {
  try {
    return typeof window !== "undefined" && Boolean(window.sessionStorage);
  } catch {
    return false;
  }
}

/**
 * 写入会话缓存字符串。写入失败时忽略，避免浏览器策略阻断页面恢复。
 */
export function setStudioSessionStorageItem(key: string, value: string): void {
  try {
    window.sessionStorage.setItem(key, value);
  } catch {
    // 会话缓存只用于当前标签页的恢复标记，失败时允许降级。
  }
}

/**
 * 读取会话缓存字符串。读取失败时返回空字符串。
 */
export function getStudioSessionStorageItem(key: string): string {
  try {
    return window.sessionStorage.getItem(key) || "";
  } catch {
    return "";
  }
}

/**
 * 删除会话缓存 key。
 */
export function removeStudioSessionStorageItem(key: string): void {
  try {
    window.sessionStorage.removeItem(key);
  } catch {
    // 清理失败不影响正常页面导航。
  }
}

/**
 * 遍历指定前缀的本地缓存 key。
 */
export function listStudioStorageKeys(prefix: string): string[] {
  const keys: string[] = [];
  for (let index = 0; index < window.localStorage.length; index += 1) {
    const key = window.localStorage.key(index);
    if (key?.startsWith(prefix)) {
      keys.push(key);
    }
  }
  return keys;
}
