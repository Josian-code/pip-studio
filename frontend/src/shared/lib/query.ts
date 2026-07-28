export type QueryValue = string | number | boolean | null | undefined;
export type QueryParams = object;

/**
 * 构建 URLSearchParams，统一过滤空值并支持数组参数重复展开。
 */
export function buildQueryParams(query: QueryParams = {}): URLSearchParams {
  const search = new URLSearchParams();

  Object.entries(query).forEach(([key, rawValue]) => {
    const value = rawValue as QueryValue | QueryValue[];
    const values = Array.isArray(value) ? value : [value];
    values.forEach((item) => {
      if (item === null || item === undefined || item === "") return;
      search.append(key, String(item));
    });
  });

  return search;
}

/**
 * 将 query 对象序列化成字符串，不带问号前缀。
 */
export function buildQueryString(query: QueryParams = {}): string {
  return buildQueryParams(query).toString();
}

/**
 * 给路径拼接 query。path 可已带 query，函数会自动选择 ? 或 &。
 */
export function appendQuery(path: string, query?: QueryParams): string {
  const queryString = buildQueryString(query);
  if (!queryString) return path;
  return `${path}${path.includes("?") ? "&" : "?"}${queryString}`;
}

/**
 * 将值转成路由 query 可用的字符串标量。
 */
export function toRouteQueryValue(value: QueryValue): string | undefined {
  if (value === null || value === undefined || value === "") return undefined;
  return String(value);
}
