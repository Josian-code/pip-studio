interface ArticleTitleLike {
  createdAt?: unknown | undefined;
  title?: unknown | undefined;
  updatedAt?: unknown | undefined;
  [key: string]: unknown;
}

export function compactTimestamp(value: Date | number | string = Date.now()) {
  const date = value instanceof Date ? value : new Date(value);
  const safeDate = Number.isNaN(date.getTime()) ? new Date() : date;
  const pad = (input: number) => String(input).padStart(2, "0");
  return `${safeDate.getFullYear()}${pad(safeDate.getMonth() + 1)}${pad(safeDate.getDate())}${pad(safeDate.getHours())}${pad(
    safeDate.getMinutes()
  )}`;
}

export function blankDraftTitle(value: Date | number | string = Date.now()) {
  return `全新创作-${compactTimestamp(value)}`;
}

export function normalizeManualDraftTitle(article: ArticleTitleLike = {}) {
  const rawTitle = String(article.title || "").trim();
  if (rawTitle && rawTitle !== "未命名文章") return rawTitle;
  return blankDraftTitle((article.createdAt || article.updatedAt || Date.now()) as Date | number | string);
}
