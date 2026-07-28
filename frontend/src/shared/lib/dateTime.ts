const LOCAL_DATE_TIME_PATTERN =
  /^\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}(?::\d{2}(?:\.\d{1,9})?)?$/;

/**
 * 解析后端 UTC 时间。兼容旧缓存中未携带 Z 的 ISO 本地时间字符串。
 */
export function parseApiUtcDateTime(value: unknown): Date | null {
  const raw = String(value || "").trim();
  if (!raw) return null;
  const normalized = LOCAL_DATE_TIME_PATTERN.test(raw)
    ? `${raw.replace(" ", "T")}Z`
    : raw;
  const date = new Date(normalized);
  return Number.isNaN(date.getTime()) ? null : date;
}
