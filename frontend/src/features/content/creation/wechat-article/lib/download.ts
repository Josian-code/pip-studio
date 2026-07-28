type DownloadNameContext = {
  displayTitle?: unknown | undefined;
  articleTitle?: unknown | undefined;
  persistedTitle?: unknown | undefined;
  articleId?: unknown | undefined;
};

export function escapeDownloadHtmlText(value: unknown): string {
  return String(value || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

export function safeArticleDownloadName(title: unknown, extension: unknown, context: DownloadNameContext = {}): string {
  const base =
    String(title || context.displayTitle || context.articleTitle || context.persistedTitle || "").trim() ||
    `article-${context.articleId || "draft"}`;
  const cleaned = base
    .replace(/[\\/:*?"<>|]+/g, "-")
    .replace(/\s+/g, "-")
    .replace(/-+/g, "-")
    .replace(/^[.-]+|[.-]+$/g, "")
    .slice(0, 80);
  return `${cleaned || "article-draft"}.${extension}`;
}

export function plainTextFromHtml(html: unknown): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(html || "");
  return String(wrapper.textContent || "")
    .replace(/\s+/g, " ")
    .trim();
}

export function triggerBrowserDownload(content: BlobPart, fileName: string, mimeType: string): void {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 250);
}
