import { AUTH_TOKEN_HEADER, AUTH_TOKEN_STORAGE_KEY } from "@/shared/config";
import { getStudioStorageItem, isStudioStorageAvailable, removeStudioStorageItem, setStudioStorageItem } from "@/shared/lib/storage";

export interface AuthTokenSnapshot {
  tokenName: string;
  tokenValue: string;
}

export interface AuthAccountSnapshot extends AuthTokenSnapshot {
  addedAt?: number | undefined;
  avatarUrl?: string | undefined;
  displayName: string;
  loginName: string;
  userId?: string | number | undefined;
}

const AUTH_ACCOUNT_STORAGE_KEY = `${AUTH_TOKEN_STORAGE_KEY}:accounts`;
export const AUTH_ACCOUNTS_CHANGED_EVENT = "pip-studio-auth-accounts-changed";

function normalizeTokenName(value: unknown): string {
  const tokenName = typeof value === "string" ? value.trim() : "";
  return tokenName || AUTH_TOKEN_HEADER;
}

function normalizeTokenValue(value: unknown): string {
  return typeof value === "string" ? value.trim() : "";
}

function normalizeText(value: unknown): string {
  return typeof value === "string" ? value.trim() : "";
}

function normalizeAccountSnapshot(value: Partial<AuthAccountSnapshot>): AuthAccountSnapshot | null {
  const tokenValue = normalizeTokenValue(value.tokenValue);
  if (!tokenValue) return null;
  const loginName = normalizeText(value.loginName);
  const displayName = normalizeText(value.displayName) || loginName || "未命名账号";
  return {
    addedAt: Number(value.addedAt || Date.now()),
    avatarUrl: normalizeText(value.avatarUrl),
    displayName,
    loginName,
    tokenName: normalizeTokenName(value.tokenName),
    tokenValue,
    userId: value.userId,
  };
}

function accountIdentityKey(account: AuthAccountSnapshot): string {
  const userId = account.userId === undefined || account.userId === null ? "" : String(account.userId);
  return userId || account.loginName || account.tokenValue;
}

function notifyAuthAccountsChanged(): void {
  if (typeof window === "undefined") return;
  window.dispatchEvent(new CustomEvent(AUTH_ACCOUNTS_CHANGED_EVENT));
}

/**
 * 保存登录接口返回的认证 token。token 只在统一 request 层读取并写入请求头。
 */
export function saveAuthToken(tokenName: unknown, tokenValue: unknown): void {
  if (!isStudioStorageAvailable()) return;
  const normalizedValue = normalizeTokenValue(tokenValue);
  if (!normalizedValue) {
    clearAuthToken();
    return;
  }
  const snapshot: AuthTokenSnapshot = {
    tokenName: normalizeTokenName(tokenName),
    tokenValue: normalizedValue,
  };
  try {
    setStudioStorageItem(AUTH_TOKEN_STORAGE_KEY, JSON.stringify(snapshot));
  } catch {
    // 本地缓存不可用时不阻断登录流程，后续请求会按未登录处理。
  }
}

/**
 * 读取本地认证 token 快照。兼容早期可能写入的纯 token 字符串。
 */
export function readAuthToken(): AuthTokenSnapshot | null {
  if (!isStudioStorageAvailable()) return null;
  const raw = getStudioStorageItem(AUTH_TOKEN_STORAGE_KEY);
  if (!raw) return null;

  try {
    const parsed = JSON.parse(raw) as Partial<AuthTokenSnapshot>;
    const tokenValue = normalizeTokenValue(parsed.tokenValue);
    if (!tokenValue) return null;
    return {
      tokenName: normalizeTokenName(parsed.tokenName),
      tokenValue,
    };
  } catch {
    const tokenValue = normalizeTokenValue(raw);
    return tokenValue ? { tokenName: AUTH_TOKEN_HEADER, tokenValue } : null;
  }
}

/**
 * 读取本机已认证过的登录账号列表。该列表只用于账号切换入口，不代表后端业务事实。
 */
export function readAuthAccounts(): AuthAccountSnapshot[] {
  if (!isStudioStorageAvailable()) return [];
  const raw = getStudioStorageItem(AUTH_ACCOUNT_STORAGE_KEY);
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .map((item) => normalizeAccountSnapshot(item as Partial<AuthAccountSnapshot>))
      .filter((item): item is AuthAccountSnapshot => Boolean(item));
  } catch {
    return [];
  }
}

/**
 * 保存一个已认证登录账号，但不替换当前正在使用的认证 token。
 */
export function saveAuthAccount(account: Partial<AuthAccountSnapshot>): void {
  if (!isStudioStorageAvailable()) return;
  const normalized = normalizeAccountSnapshot(account);
  if (!normalized) return;
  const existing = readAuthAccounts();
  const nextKey = accountIdentityKey(normalized);
  const next = [normalized, ...existing.filter((item) => accountIdentityKey(item) !== nextKey)];
  try {
    setStudioStorageItem(AUTH_ACCOUNT_STORAGE_KEY, JSON.stringify(next));
    notifyAuthAccountsChanged();
  } catch {
    // 本地缓存不可用时不阻断认证流程。
  }
}

/**
 * 清理本地认证 token，用于退出登录和登录失效。
 */
export function clearAuthToken(): void {
  if (!isStudioStorageAvailable()) return;
  try {
    removeStudioStorageItem(AUTH_TOKEN_STORAGE_KEY);
  } catch {
    // 忽略浏览器 storage 策略导致的清理异常。
  }
}
