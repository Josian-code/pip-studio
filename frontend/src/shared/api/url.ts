import { API_BASE_URL } from "@/shared/config";
import { appendQuery, type QueryParams } from "@/shared/lib/query";

/**
 * 拼接后端 API 请求地址，统一处理 context-path、绝对 URL 和 query 参数。
 */
export function buildApiUrl(path: string, query?: QueryParams): string {
  const isAbsolute = /^https?:\/\//i.test(path);
  const url = isAbsolute || !API_BASE_URL ? path : `${API_BASE_URL}${path.startsWith("/") ? "" : "/"}${path}`;
  return appendQuery(url, query);
}
