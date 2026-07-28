import { API_PROXY_PREFIXES } from "./api-prefixes";

const DEFAULT_REQUEST_TIMEOUT_MS = 30000;

/**
 * 前端应用标题，用于浏览器标题、部署标识和未来多前端包区分。
 */
export const APP_TITLE = String(import.meta.env["VITE_APP_TITLE"] || "Pip Studio");

/**
 * 前端应用部署基础路径。Spring Boot 配置 context-path 时，需要与该路径保持一致。
 */
export const APP_BASE_URL = normalizeAppBase(import.meta.env.BASE_URL);

/**
 * 后端 API 基础路径。为空时使用同源相对路径，适配 Spring Boot static 同容器部署。
 */
export const API_BASE_URL = resolveApiBaseUrl(import.meta.env["VITE_BASE_API"], APP_BASE_URL);

/**
 * 拼接公开静态资源路径，避免 public 资源在非根路径部署时丢失 context-path。
 */
export function buildPublicAssetUrl(path: string): string {
  const normalizedPath = String(path || "").replace(/^\/+/, "");
  return `${APP_BASE_URL}${normalizedPath}`;
}

/**
 * 默认请求超时时间，单位毫秒。
 */
export const REQUEST_TIMEOUT_MS = normalizedPositiveNumber(
  import.meta.env["VITE_REQUEST_TIMEOUT_MS"],
  DEFAULT_REQUEST_TIMEOUT_MS
);

/**
 * 登录失效事件名。request 只派发事件，具体跳转和清理由 router/session 边界处理。
 */
export const AUTH_EXPIRED_EVENT = "pip-studio:auth-expired";

/**
 * 本地缓存 key 前缀，避免同域多前端包互相覆盖。
 */
export const STORAGE_KEY_PREFIX = "pip-studio:";

/**
 * 默认认证 token 请求头名称，必须与后端 Sa-Token token-name 保持一致。
 */
export const AUTH_TOKEN_HEADER = "pip_studio_token";

/**
 * 前端保存认证 token 的本地缓存 key。
 */
export const AUTH_TOKEN_STORAGE_KEY = `${STORAGE_KEY_PREFIX}auth-token`;

export { API_PROXY_PREFIXES };

function normalizeAppBase(value: unknown): string {
  const rawValue = typeof value === "string" && value.trim() ? value.trim() : "/";
  if (/^https?:\/\//i.test(rawValue)) return rawValue.endsWith("/") ? rawValue : `${rawValue}/`;
  if (rawValue === "/") return "/";
  return `/${rawValue.replace(/^\/+|\/+$/g, "")}/`;
}

function normalizeBaseUrl(value: unknown): string {
  if (typeof value !== "string") return "";
  const rawValue = value.trim();
  if (!rawValue || rawValue === "/") return "";
  return rawValue.replace(/\/+$/, "");
}

function resolveApiBaseUrl(value: unknown, appBaseUrl: string): string {
  const explicitBaseUrl = normalizeBaseUrl(value);
  if (explicitBaseUrl) return explicitBaseUrl;
  return appBaseUrl === "/" || /^https?:\/\//i.test(appBaseUrl) ? "" : appBaseUrl.replace(/\/+$/, "");
}

function normalizedPositiveNumber(value: unknown, fallback: number): number {
  const parsed = Number(value);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
}
