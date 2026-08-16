const AUTH_TOKEN_HEADER = 'pip_studio_token';
const AUTH_TOKEN_STORAGE_KEY = 'pip-studio:auth-token';

interface PipAuthTokenSnapshot {
  tokenName: string;
  tokenValue: string;
}

function normalizeTokenName(value: unknown) {
  const tokenName = typeof value === 'string' ? value.trim() : '';
  return tokenName || AUTH_TOKEN_HEADER;
}

function normalizeTokenValue(value: unknown) {
  return typeof value === 'string' ? value.trim() : '';
}

/** 读取 C 端与管理台共享的 Pip Studio 登录 token。 */
export function readPipAuthToken(): PipAuthTokenSnapshot | null {
  if (typeof localStorage === 'undefined') return null;
  const raw = localStorage.getItem(AUTH_TOKEN_STORAGE_KEY);
  if (!raw) return null;

  try {
    const parsed = JSON.parse(raw) as Partial<PipAuthTokenSnapshot>;
    const tokenValue = normalizeTokenValue(parsed.tokenValue);
    if (!tokenValue) return null;
    return {
      tokenName: normalizeTokenName(parsed.tokenName),
      tokenValue,
    };
  } catch {
    const tokenValue = normalizeTokenValue(raw);
    return tokenValue
      ? { tokenName: AUTH_TOKEN_HEADER, tokenValue }
      : null;
  }
}

/** 保存 Pip Studio 登录 token，保持 C 端和管理台登录态一致。 */
export function savePipAuthToken(
  tokenName: unknown,
  tokenValue: unknown,
) {
  if (typeof localStorage === 'undefined') return;
  const normalizedValue = normalizeTokenValue(tokenValue);
  if (!normalizedValue) {
    clearPipAuthToken();
    return;
  }
  localStorage.setItem(
    AUTH_TOKEN_STORAGE_KEY,
    JSON.stringify({
      tokenName: normalizeTokenName(tokenName),
      tokenValue: normalizedValue,
    } satisfies PipAuthTokenSnapshot),
  );
}

/** 清理 Pip Studio 共享登录 token。 */
export function clearPipAuthToken() {
  if (typeof localStorage === 'undefined') return;
  localStorage.removeItem(AUTH_TOKEN_STORAGE_KEY);
}

export { AUTH_TOKEN_HEADER };
