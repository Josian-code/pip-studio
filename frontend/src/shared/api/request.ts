import { AUTH_EXPIRED_EVENT, REQUEST_TIMEOUT_MS } from "@/shared/config";
import type { QueryParams } from "@/shared/lib/query";
import { clearAuthToken, readAuthToken } from "./auth-token";
import { buildApiUrl } from "./url";

const AUTH_EXPIRED_REDIRECT_PATH = "/";
const AUTH_EXPIRED_CODE = 11001;

interface JsonObject {
  [key: string]: unknown;
}

interface BaseResult<T = unknown> extends JsonObject {
  code: unknown;
  message: unknown;
  data?: T | undefined;
}

interface InternalRequestOptions extends RequestOptions {
  method?: "GET" | "POST" | "PUT" | "DELETE" | "PATCH" | undefined;
  body?: BodyInit | null | undefined;
  json?: unknown | undefined;
  headers?: HeadersInit | undefined;
  accept?: string | undefined;
  contentType?: string | undefined;
}

export interface RequestError extends Error {
  status?: number | undefined;
  code?: unknown | undefined;
  payload?: unknown | undefined;
  data?: unknown | undefined;
  redirectTo?: string | undefined;
}

export interface RequestOptions {
  signal?: AbortSignal | null | undefined;
  query?: QueryParams | undefined;
  timeoutMs?: number | undefined;
  silentAuthExpired?: boolean | undefined;
}

export interface StreamRequestOptions extends RequestOptions {
  onEvent?: ((event: unknown) => void) | undefined;
}

export interface BlobRequestOptions extends RequestOptions {
  filename?: string | undefined;
}

export interface RequestClient {
  get<T = unknown>(path: string, options?: RequestOptions): Promise<T>;
  postJson<T = unknown>(path: string, data?: unknown, options?: RequestOptions): Promise<T>;
  postForm<T = unknown>(path: string, formData: FormData, options?: RequestOptions): Promise<T>;
  getBlob(path: string, options?: BlobRequestOptions): Promise<Blob>;
}

function isRecord(payload: unknown): payload is JsonObject {
  return Boolean(payload) && typeof payload === "object" && !Array.isArray(payload);
}

function isBaseResult(payload: unknown): payload is BaseResult {
  return (
    isRecord(payload) &&
    Object.prototype.hasOwnProperty.call(payload, "code") &&
    Object.prototype.hasOwnProperty.call(payload, "message")
  );
}

function isBaseResultSuccess(payload: BaseResult) {
  return Number(payload.code) === 200;
}

function mergeSignals(signal: AbortSignal | null | undefined, timeoutMs: number) {
  if (timeoutMs === 0 && signal) return { signal, cleanup: () => {} };
  const controller = new AbortController();
  const timeout = window.setTimeout(() => controller.abort(new Error("请求超时")), timeoutMs);

  const abort = () => controller.abort(signal?.reason);
  if (signal?.aborted) {
    abort();
  } else {
    signal?.addEventListener("abort", abort, { once: true });
  }

  return {
    signal: controller.signal,
    cleanup: () => {
      window.clearTimeout(timeout);
      signal?.removeEventListener("abort", abort);
    },
  };
}

function isAuthExpiredError(error: RequestError): boolean {
  return error.status === 401 || Number(error.code) === AUTH_EXPIRED_CODE;
}

function emitAuthExpired(error: RequestError, options: RequestOptions) {
  if (options.silentAuthExpired || !isAuthExpiredError(error) || typeof window === "undefined") return;
  clearAuthToken();
  window.dispatchEvent(
    new CustomEvent(AUTH_EXPIRED_EVENT, {
      detail: {
        redirectTo: error.redirectTo || AUTH_EXPIRED_REDIRECT_PATH,
        message: error.message,
      },
    })
  );
}

function buildRequestError(response: Response, payload: unknown): RequestError {
  const data = isBaseResult(payload) ? payload.data : payload;
  const payloadRecord = isRecord(payload) ? payload : {};
  const dataRecord = isRecord(data) ? data : {};
  const message = payloadRecord["message"] || dataRecord["message"] || `请求失败（${response.status}）`;
  const err = new Error(String(message)) as RequestError;
  err.status = response.status;
  err.code = isBaseResult(payload) ? payload.code : undefined;
  err.payload = payload;
  err.data = data;
  err.redirectTo = isAuthExpiredError(err) ? AUTH_EXPIRED_REDIRECT_PATH : "";
  return err;
}

async function readJsonPayload(response: Response): Promise<unknown> {
  const text = await response.text();
  if (!text) return {};

  try {
    return JSON.parse(text);
  } catch {
    return { ok: false, message: text };
  }
}

async function parseJson<T = unknown>(response: Response, options: RequestOptions): Promise<T> {
  const payload = await readJsonPayload(response);

  if (!response.ok) {
    const error = buildRequestError(response, payload);
    emitAuthExpired(error, options);
    throw error;
  }

  if (isBaseResult(payload)) {
    if (!isBaseResultSuccess(payload)) {
      const error = buildRequestError(response, payload);
      emitAuthExpired(error, options);
      throw error;
    }
    return (payload.data ?? {}) as T;
  }

  return payload as T;
}

async function requestRaw(path: string, options: InternalRequestOptions = {}) {
  const { signal, cleanup } = mergeSignals(options.signal, options.timeoutMs ?? REQUEST_TIMEOUT_MS);
  const headers = new Headers(options.headers);

  headers.set("Accept", options.accept ?? "application/json");
  if (options.contentType) {
    headers.set("Content-Type", options.contentType);
  }
  const authToken = readAuthToken();
  if (authToken && !headers.has(authToken.tokenName)) {
    headers.set(authToken.tokenName, authToken.tokenValue);
  }

  const body = options.json !== undefined ? JSON.stringify(options.json) : options.body;
  const init: RequestInit = {
    method: options.method ?? "GET",
    credentials: "omit",
    headers,
    signal,
  };
  if (body !== undefined) {
    init.body = body;
  }
  const response = await fetch(buildApiUrl(path, options.query), init).finally(cleanup);

  return response;
}

/** SSE 与普通请求使用相同的登录请求头，读取正文期间保留调用方的取消信号。 */
export async function apiGetEventStream(path: string, options: RequestOptions, signal: AbortSignal) {
  const response = await requestRaw(path, { ...options, accept: "text/event-stream", signal, timeoutMs: 0 });
  if (!response.ok) await parseJson(response, options);
  return response;
}

async function requestJson<T = unknown>(path: string, options: InternalRequestOptions = {}): Promise<T> {
  const response = await requestRaw(path, options);
  return parseJson<T>(response, options);
}

function parseNdjsonLine(line: string): unknown {
  try {
    return JSON.parse(line);
  } catch {
    return { type: "raw", data: line };
  }
}

async function consumeNdjson(response: Response, onEvent?: (event: unknown) => void) {
  if (!response.body) {
    throw new Error("当前浏览器不支持流式响应。");
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";

  while (true) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    let lineBreakIndex = buffer.indexOf("\n");
    while (lineBreakIndex !== -1) {
      const line = buffer.slice(0, lineBreakIndex).trim();
      buffer = buffer.slice(lineBreakIndex + 1);
      if (line) onEvent?.(parseNdjsonLine(line));
      lineBreakIndex = buffer.indexOf("\n");
    }
  }

  const tail = buffer.trim();
  if (tail) onEvent?.(parseNdjsonLine(tail));
}

/**
 * 发送 GET 查询请求，自动拼接 query、解包统一响应并处理登录失效事件。
 */
export async function apiGet<T = unknown>(path: string, options: RequestOptions = {}): Promise<T> {
  return requestJson<T>(path, {
    ...options,
    method: "GET",
  });
}

/**
 * 发送 JSON 写请求，自动设置 Content-Type、解包统一响应并处理业务错误。
 */
export async function apiPostJson<T = unknown>(path: string, data?: unknown, options: RequestOptions = {}): Promise<T> {
  return requestJson<T>(path, {
    ...options,
    method: "POST",
    json: data ?? {},
    contentType: "application/json",
  });
}

/**
 * 发送表单写请求，用于上传、授权回调和 multipart 场景。
 */
export async function apiPostForm<T = unknown>(
  path: string,
  formData: FormData,
  options: RequestOptions = {}
): Promise<T> {
  return requestJson<T>(path, {
    ...options,
    method: "POST",
    body: formData,
  });
}

/**
 * 下载二进制资源，不套普通 JSON 解包逻辑。
 */
export async function apiGetBlob(path: string, options: BlobRequestOptions = {}): Promise<Blob> {
  const response = await requestRaw(path, {
    ...options,
    method: "GET",
    accept: "application/octet-stream,*/*",
  });

  if (!response.ok) {
    const payload = await readJsonPayload(response);
    const error = buildRequestError(response, payload);
    emitAuthExpired(error, options);
    throw error;
  }

  return response.blob();
}

/**
 * 发送 multipart NDJSON 流式请求，逐行解析事件并通过 onEvent 返回。
 */
export async function apiStreamForm(
  path: string,
  formData: FormData,
  options: StreamRequestOptions = {}
): Promise<void> {
  const response = await requestRaw(path, {
    ...options,
    method: "POST",
    body: formData,
    accept: "application/x-ndjson, application/json",
  });

  if (!response.ok) {
    await parseJson(response, options);
    return;
  }

  await consumeNdjson(response, options.onEvent);
}

/**
 * 发送 JSON NDJSON 流式请求，适用于生成、任务和 Agent 输出。
 */
export async function apiStreamJson(path: string, data?: unknown, options: StreamRequestOptions = {}): Promise<void> {
  const response = await requestRaw(path, {
    ...options,
    method: "POST",
    json: data ?? {},
    contentType: "application/json",
    accept: "application/x-ndjson, application/json",
  });

  if (!response.ok) {
    await parseJson(response, options);
    return;
  }

  await consumeNdjson(response, options.onEvent);
}

export const requestClient: RequestClient = {
  get: apiGet,
  postJson: apiPostJson,
  postForm: apiPostForm,
  getBlob: apiGetBlob,
};
