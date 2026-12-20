import { stripPreviewEditingAttrs } from "@/features/content/rich-editor";

import { createZipBlob, type ZipFileEntry } from "@/shared/lib/zip";

export type HtmlDownloadPackageOptions = {
  baseUrl?: unknown | undefined;
  fetchResource?: typeof fetch | undefined;
  htmlFileName?: unknown | undefined;
};

export type HtmlDownloadPackageResult = {
  failedImageCount: number;
  html: string;
  imageCount: number;
  zip: Blob;
};

type ImageAsset = {
  bytes: Uint8Array;
  extension: string;
};

const PREVIEW_EXPORT_REMOVE_SELECTOR = [
  "#pip-preview-toolbar",
  "#pip-preview-interaction-style",
  ".pip-preview-context-menu",
  ".pip-preview-image-resize-popover",
  ".pip-inline-image-actions",
].join(",");

const IMAGE_MIME_EXTENSIONS: Record<string, string> = {
  "image/apng": "apng",
  "image/avif": "avif",
  "image/gif": "gif",
  "image/jpeg": "jpg",
  "image/jpg": "jpg",
  "image/png": "png",
  "image/svg+xml": "svg",
  "image/webp": "webp",
};

function parseHtmlDocument(html: unknown): Document {
  return new DOMParser().parseFromString(String(html || ""), "text/html");
}

function serializeHtmlDocument(doc: Document): string {
  return `<!doctype html>\n${doc.documentElement.outerHTML}`;
}

function htmlFromPreviewDocument(doc: Document): string {
  return serializeHtmlDocument(doc);
}

function documentBaseUrl(doc: Document | null | undefined, fallback: unknown): string {
  return String(fallback || doc?.baseURI || window.location.href || "").trim();
}

function resolveImageUrl(src: string, baseUrl: string): string {
  try {
    return new URL(src, baseUrl || window.location.href).href;
  } catch {
    return src;
  }
}

function extensionFromMimeType(mimeType: unknown): string {
  const normalized = (String(mimeType || "").split(";")[0] || "").trim().toLowerCase();
  return IMAGE_MIME_EXTENSIONS[normalized] || "";
}

function extensionFromUrl(url: unknown): string {
  const pathname = (() => {
    try {
      return new URL(String(url || ""), window.location.href).pathname;
    } catch {
      return (
        String(url || "")
          .split("?")[0]
          ?.split("#")[0] || ""
      );
    }
  })();
  const match = pathname.match(/\.([a-z0-9]{2,5})$/i);
  const extension = String(match?.[1] || "").toLowerCase();
  return /^(apng|avif|gif|jpe?g|png|svg|webp)$/.test(extension) ? (extension === "jpeg" ? "jpg" : extension) : "";
}

function safeHtmlFileName(value: unknown): string {
  const name = String(value || "index.html")
    .replace(/\\/g, "/")
    .split("/")
    .filter(Boolean)
    .pop();
  const cleaned = String(name || "index.html")
    .replace(/[\\/:*?"<>|]+/g, "-")
    .replace(/\s+/g, "-")
    .replace(/-+/g, "-")
    .replace(/^[.-]+|[.-]+$/g, "");
  return /\.html?$/i.test(cleaned) ? cleaned : `${cleaned || "index"}.html`;
}

function decodeDataUri(src: string): ImageAsset | null {
  const match = src.match(/^data:([^;,]+)?(;base64)?,([\s\S]*)$/i);
  if (!match) return null;
  const mimeType = match[1] || "application/octet-stream";
  const isBase64 = Boolean(match[2]);
  const payload = match[3] || "";
  const binary = isBase64 ? atob(payload.replace(/\s+/g, "")) : decodeURIComponent(payload);
  const bytes = new Uint8Array(binary.length);
  for (let index = 0; index < binary.length; index += 1) {
    bytes[index] = binary.charCodeAt(index);
  }
  return {
    bytes,
    extension: extensionFromMimeType(mimeType) || "bin",
  };
}

async function fetchImageAsset(src: string, baseUrl: string, fetchResource: typeof fetch): Promise<ImageAsset | null> {
  if (!src || /^javascript:/i.test(src)) return null;
  const dataAsset = decodeDataUri(src);
  if (dataAsset) return dataAsset;

  const url = resolveImageUrl(src, baseUrl);
  const response = await fetchResource(url, { credentials: "include" });
  if (!response.ok) return null;
  const blob = await response.blob();
  const bytes = new Uint8Array(await blob.arrayBuffer());
  return {
    bytes,
    extension:
      extensionFromMimeType(blob.type || response.headers.get("content-type")) || extensionFromUrl(url) || "bin",
  };
}

function stripDownloadOnlyState(doc: Document): void {
  doc.querySelectorAll(PREVIEW_EXPORT_REMOVE_SELECTOR).forEach((node) => node.remove());
  stripPreviewEditingAttrs(doc.body);
  doc.querySelectorAll("[data-preview-image-drag-handle]").forEach((node) => {
    node.removeAttribute("data-preview-image-drag-handle");
    node.removeAttribute("draggable");
  });
  doc.defaultView?.getSelection?.()?.removeAllRanges();
}

type HtmlDownloadResourceOptions = {
  baseUrl: string;
  fetchResource: NonNullable<HtmlDownloadPackageOptions["fetchResource"]>;
};

async function localizeImages(
  doc: Document,
  options: HtmlDownloadResourceOptions
): Promise<{ failedImageCount: number; files: ZipFileEntry[]; imageCount: number }> {
  const files: ZipFileEntry[] = [];
  const resolvedImages = new Map<string, Promise<string | null>>();
  let failedImageCount = 0;

  async function localPathForImage(src: string): Promise<string | null> {
    const resolvedSrc = /^data:/i.test(src) ? src : resolveImageUrl(src, options.baseUrl);
    const existing = resolvedImages.get(resolvedSrc);
    if (existing) return existing;
    const promise = (async () => {
      try {
        const asset = await fetchImageAsset(src, options.baseUrl, options.fetchResource);
        if (!asset || !asset.bytes.length) return null;
        const filePath = `images/image-${String(files.length + 1).padStart(3, "0")}.${asset.extension}`;
        files.push({ path: filePath, data: asset.bytes });
        return filePath;
      } catch {
        return null;
      }
    })();
    resolvedImages.set(resolvedSrc, promise);
    return promise;
  }

  const images = Array.from(doc.querySelectorAll("img"));
  for (const image of images) {
    const src = String(image.getAttribute("src") || "").trim();
    if (!src) continue;
    const localPath = await localPathForImage(src);
    if (localPath) {
      image.setAttribute("src", localPath);
      image.removeAttribute("srcset");
      image.removeAttribute("data-src");
      image.removeAttribute("data-original");
    } else {
      failedImageCount += 1;
    }
  }
  return {
    failedImageCount,
    files,
    imageCount: files.length,
  };
}

export async function buildHtmlDownloadPackage(
  source: Document | string,
  options: HtmlDownloadPackageOptions = {}
): Promise<HtmlDownloadPackageResult> {
  const sourceDoc = typeof source === "string" ? null : source;
  const rawHtml = typeof source === "string" ? source : htmlFromPreviewDocument(source);
  const parsed = parseHtmlDocument(rawHtml);
  stripDownloadOnlyState(parsed);
  const imageResult = await localizeImages(parsed, {
    baseUrl: documentBaseUrl(sourceDoc, options.baseUrl),
    fetchResource: options.fetchResource || fetch,
  });
  const html = serializeHtmlDocument(parsed);
  const zip = await createZipBlob([
    {
      path: safeHtmlFileName(options.htmlFileName),
      data: html,
    },
    ...imageResult.files,
  ]);
  return {
    failedImageCount: imageResult.failedImageCount,
    html,
    imageCount: imageResult.imageCount,
    zip,
  };
}

export function cleanPreviewHtmlForDownload(source: Document | string): string {
  const parsed = parseHtmlDocument(typeof source === "string" ? source : htmlFromPreviewDocument(source));
  stripDownloadOnlyState(parsed);
  return serializeHtmlDocument(parsed);
}
