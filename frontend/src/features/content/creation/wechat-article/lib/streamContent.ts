type NormalizedTitleResult = {
  body?: unknown | undefined;
};

type StreamContentOptions = {
  currentBody?: unknown | undefined;
  currentFormat?: unknown | undefined;
  force?: unknown | undefined;
  normalizeHtmlSource?: ((raw: string, title: unknown) => unknown) | undefined;
  separateLeadingTitle?: ((raw: string, format: unknown, title: unknown) => NormalizedTitleResult | null) | undefined;
  title?: unknown | undefined;
};

export function containsStreamPlaceholderMarker(content: unknown): boolean {
  return String(content || "").includes('data-stream-placeholder="1"');
}

export function normalizedIncomingStreamBody(
  content: unknown = "",
  format: unknown = "markdown",
  options: StreamContentOptions = {}
): string {
  const raw = String(content || "");
  const nextFormat = format || options.currentFormat || "markdown";
  const title = options.title || "";
  if (nextFormat === "html") {
    return (options.normalizeHtmlSource?.(raw, title) || "") as string;
  }
  return (options.separateLeadingTitle?.(raw, nextFormat, title)?.body || "") as string;
}

export function plainStreamContentLength(
  content: unknown = "",
  format: unknown = "markdown",
  options: StreamContentOptions = {}
): number {
  const body = normalizedIncomingStreamBody(content, format, options);
  if (format === "html") {
    if (typeof document !== "undefined") {
      const host = document.createElement("div");
      host.innerHTML = body;
      return (host.textContent || "").replace(/\s+/g, "").length;
    }
    return String(body || "")
      .replace(/<[^>]*>/g, "")
      .replace(/\s+/g, "").length;
  }
  return String(body || "").replace(/[#>*_`\-\s]/g, "").length;
}

export function shouldApplyFinalStreamContent(
  content: unknown = "",
  format: unknown = "markdown",
  options: StreamContentOptions = {}
): boolean {
  const finalBody = normalizedIncomingStreamBody(content, format, options).trim();
  if (!finalBody) return false;
  const currentBody = String(options.currentBody || "").trim();
  if (!currentBody) return true;
  if (finalBody === currentBody) return false;
  if (options.force) return true;
  const finalLength = plainStreamContentLength(content, format, options);
  const currentLength = plainStreamContentLength(currentBody, options.currentFormat || format, options);
  return finalLength + 80 >= currentLength;
}
