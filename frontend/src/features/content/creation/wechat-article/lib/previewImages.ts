import { clampPreviewImageWidthPercent } from "./previewImageSizing";
import { collectHtmlSourceLogicalBlocks } from "./htmlSourceBlocks";
import { restoreRangeEndpoint } from "./previewSelectionRange";
import type { PlanImageLike } from "../types/planImageTypes";

type FileLike = {
  name?: unknown | undefined;
  type?: unknown | undefined;
};

type HtmlMutationResult = {
  html: string;
};

type ReplaceImagePlaceholderResult = HtmlMutationResult & {
  replaced: boolean;
};

type InsertImageResult = HtmlMutationResult & {
  inserted: boolean;
};

type PreviewImageInfo = {
  alt: string;
  src: string;
};

type RangeSnapshotLike = {
  end?: unknown | undefined;
  sourceIndex?: unknown | undefined;
  start?: unknown | undefined;
};

function escapeHtml(text: unknown): string {
  return String(text || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

function looksLikeImageFileName(value: unknown): boolean {
  const fileName = String(value || "")
    .trim()
    .split(/[\\/]/)
    .pop();
  return Boolean(fileName && /^[^\\/<>:"|?*]{1,180}\.(?:png|jpe?g|webp|gif)$/i.test(fileName));
}

export function inferPreviewImageFileName(file: FileLike | null | undefined): string {
  if (file?.name) return String(file.name);
  if (file?.type === "image/jpeg") return "inline-image.jpg";
  if (file?.type === "image/webp") return "inline-image.webp";
  if (file?.type === "image/gif") return "inline-image.gif";
  return "inline-image.png";
}

export function cleanImageCaptionText(value: unknown): string {
  const text = String(value || "")
    .replace(/^(?:\[|【)?\s*(?:正文\s*)?(?:插图|配图|图片)\s*\d*\s*[：:]\s*/, "")
    .replace(/\s+/g, " ")
    .trim();
  if (looksLikeImageFileName(text)) return "";
  if (!text || ["配图", "正文配图", "AI配图", "AI 配图", "图片", "图片说明"].includes(text)) return "";
  const chunks = text
    .split(/[，,；;。]/)
    .map((item) => item.trim())
    .filter(Boolean);
  if (chunks.length <= 1) return text;
  const promptDetailRe =
    /(?:\b\d+\s*[:：]\s*\d+\b|横版|竖版|尺寸|分辨率|风格|配色|色调|镜头|构图|光影|景深|背景|渐变|高清|超清|水印|二维码|不要文字|无文字|prompt|提示词|海报感|插画风|写实|3d|矢量|像素)/i;
  const kept = chunks.filter((chunk) => !promptDetailRe.test(chunk));
  return (kept.length ? kept : chunks).join("，").trim();
}

export function imageCaptionFromPrompt(prompt: unknown): string {
  const text = String(prompt || "")
    .replace(/\s+/g, " ")
    .trim();
  if (!text) return "";
  const patterns = [
    /(?:这张图|图片|插图)?\s*(?:帮助读者理解|用于说明|用于展示|展示|说明|呈现)\s*([^，,。；;：:]{4,60})/,
    /段落关键点[：:]\s*([^，,。；;]{4,60})/,
  ];
  for (const pattern of patterns) {
    const match = text.match(pattern);
    const caption = cleanImageCaptionText(match?.[1] || "");
    if (caption) return caption;
  }
  const promptDetailRe =
    /(?:\b\d+\s*[:：]\s*\d+\b|横版|竖版|尺寸|分辨率|风格|配色|色调|镜头|构图|光影|景深|背景|渐变|高清|超清|水印|二维码|不要文字|无文字|prompt|提示词|海报感|插画风|写实|3d|矢量|像素)/i;
  return (
    text
      .split(/[，,。；;\n]/)
      .map((item) => cleanImageCaptionText(item))
      .find((item) => item && !promptDetailRe.test(item)) || ""
  );
}

export function generatedInlineImageSourceHtml(
  url: unknown,
  alt: unknown = "正文配图",
  imageId: unknown = "",
  prompt: unknown = "",
  caption: unknown = "",
  widthPercent: unknown = 100
): string {
  const safeSrc = escapeHtml(url);
  const safeAlt = escapeHtml(alt || "正文配图");
  const captionText = cleanImageCaptionText(caption) || cleanImageCaptionText(alt) || imageCaptionFromPrompt(prompt);
  const safeCaption = escapeHtml(captionText);
  const safeImageId = escapeHtml(imageId || `retry_${Date.now()}`);
  const safePrompt = escapeHtml(prompt || "");
  const width = clampPreviewImageWidthPercent(widthPercent);
  return (
    `<p data-template-block="image" data-generated-inline-image="1" data-ww-source="template-asset" ` +
    `data-image-id="${safeImageId}" data-plan-anchor-role="image" data-plan-anchor-id="image-manual-${safeImageId}" ` +
    `data-image-alt="${safeAlt}" data-image-caption="${safeCaption}" data-image-width="${width}"${safePrompt ? ` data-image-prompt="${safePrompt}"` : ""} style="margin:18px 0;text-align:center;">` +
    `<img src="${safeSrc}" alt="${safeAlt}" style="width:${width}%;max-width:100%;height:auto;border-radius:10px;display:block;margin:0 auto;" />` +
    (safeCaption
      ? `<span style="display:block;margin-top:6px;color:#64748b;font-size:12px;line-height:1.6;">${safeCaption}</span>`
      : "") +
    `</p>`
  );
}

export function imageCaptionFromSourceNode(node: unknown): string {
  if (!isDomElement(node)) return "";
  return (
    cleanImageCaptionText(node.getAttribute("data-image-caption")) ||
    cleanImageCaptionText(
      node.querySelector?.("[data-image-caption]")?.getAttribute?.("data-image-caption") ||
        node.querySelector?.("[data-image-caption]")?.textContent
    ) ||
    cleanImageCaptionText(node.querySelector?.("figcaption,span")?.textContent) ||
    cleanImageCaptionText(node.getAttribute("data-image-alt") || node.querySelector?.("img")?.getAttribute?.("alt"))
  );
}

export function imagePlaceholderTargetFromEventTarget(target: unknown): Element | null {
  const candidate = isDomElement(target)
    ? target
    : ((target as { parentElement?: Element | null } | null)?.parentElement ?? null);
  return candidate?.closest?.("[data-pip-image-placeholder='1']") || null;
}

export function imagePlaceholderBlockFromTarget(target: unknown): Element | null {
  const placeholder = imagePlaceholderTargetFromEventTarget(target);
  if (!isDomElement(placeholder)) return null;
  const block = placeholder.closest?.("[data-preview-source-index], [data-preview-block-index]");
  return isDomElement(block) ? block : null;
}

export function imagePlaceholderCaptionText(block: unknown): string {
  const element = isDomElement(block) ? block : null;
  const caption = String(element?.querySelector?.("[data-pip-image-caption]")?.textContent || "")
    .replace(/\s+/g, " ")
    .trim();
  return caption || "配图";
}

export function inlinePreviewImageHtml(url: unknown, alt: unknown = "配图"): string {
  const safeSrc = escapeHtml(url);
  const safeAlt = escapeHtml(alt || "配图");
  return `<img src="${safeSrc}" alt="${safeAlt}" style="max-width:100%;height:auto;border-radius:10px;display:block;margin:0 auto 8px;" />`;
}

export function shouldReplaceImagePlaceholderCaption(value: unknown): boolean {
  const text = String(value || "")
    .replace(/\s+/g, " ")
    .trim();
  return !text || ["配图", "正文配图", "图片说明", "图片说明小字，可以直接改成图注。"].includes(text);
}

export function replacePreviewImagePlaceholderInHtml(
  sourceHtml: unknown,
  sourceIndex: unknown,
  url: unknown,
  alt: unknown = "配图"
): ReplaceImagePlaceholderResult {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const target = collectHtmlSourceLogicalBlocks(wrapper)[Number(sourceIndex)] || null;
  if (!isDomElement(target)) return { replaced: false, html: String(sourceHtml || "") };
  const placeholder = target.querySelector?.("[data-pip-image-placeholder='1']");
  if (!isDomElement(placeholder)) return { replaced: false, html: String(sourceHtml || "") };

  const template = document.createElement("template");
  template.innerHTML = inlinePreviewImageHtml(url, alt);
  const image = template.content.firstElementChild;
  if (!isDomElement(image)) return { replaced: false, html: String(sourceHtml || "") };
  placeholder.replaceWith(image);

  const caption = target.querySelector?.("[data-pip-image-caption]");
  if (isDomElement(caption) && shouldReplaceImagePlaceholderCaption(caption.textContent)) {
    caption.textContent = String(alt || "配图").trim() || "配图";
  }
  target.setAttribute("data-template-block", "image");
  target.setAttribute("data-pip-image-component", "1");
  if (!String(target.getAttribute("data-ww-source") || "").trim()) {
    target.setAttribute("data-ww-source", "template-asset");
  }

  return { replaced: true, html: wrapper.innerHTML.trim() };
}

export function previewLargeImageInfo(image: unknown): PreviewImageInfo | null {
  if (!isDomElement(image)) return null;
  const src = String((image as HTMLImageElement).currentSrc || image.getAttribute("src") || "").trim();
  if (!src) return null;
  const caption =
    image
      .closest?.("[data-generated-inline-image],figure,p,section,div")
      ?.querySelector?.("[data-image-caption],figcaption,span")?.textContent ||
    image.getAttribute("alt") ||
    "正文配图";
  return {
    src,
    alt:
      String(caption || "正文配图")
        .replace(/\s+/g, " ")
        .trim() || "正文配图",
  };
}

export function insertPreviewImageAtSnapshotInHtml(
  sourceHtml: unknown,
  snapshot: RangeSnapshotLike | null | undefined,
  url: unknown,
  alt: unknown = "配图"
): InsertImageResult {
  if (!snapshot) return { inserted: false, html: String(sourceHtml || "") };
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const target = collectHtmlSourceLogicalBlocks(wrapper)[Number(snapshot.sourceIndex)] || null;
  if (!isDomElement(target)) return { inserted: false, html: String(sourceHtml || "") };

  const start = restoreRangeEndpoint(target, snapshot.start);
  const end = restoreRangeEndpoint(target, snapshot.end);
  if (!start || !end) return { inserted: false, html: String(sourceHtml || "") };

  const range = document.createRange();
  range.setStart(start.node, start.offset);
  range.setEnd(end.node, end.offset);

  const template = document.createElement("template");
  template.innerHTML = inlinePreviewImageHtml(url, alt);
  const fragment = document.createDocumentFragment();
  Array.from(template.content.childNodes || []).forEach((child) => fragment.appendChild(child));
  if (!fragment.childNodes.length) return { inserted: false, html: String(sourceHtml || "") };

  range.deleteContents();
  range.insertNode(fragment);

  return { inserted: true, html: wrapper.innerHTML.trim() };
}

export function planImagePromptText(image: PlanImageLike | null | undefined): string {
  return String(
    image?.prompt ||
      image?.imagePrompt ||
      image?.image_prompt ||
      image?.generationPrompt ||
      image?.generation_prompt ||
      ""
  ).trim();
}

export function planImageCaption(image: PlanImageLike | null | undefined, fallback: unknown = ""): string {
  return (
    cleanImageCaptionText(
      image?.caption ||
        image?.imageCaption ||
        image?.image_caption ||
        image?.title ||
        image?.imageTitle ||
        image?.image_title ||
        image?.figcaption ||
        image?.role ||
        image?.alt ||
        fallback
    ) ||
    imageCaptionFromPrompt(planImagePromptText(image)) ||
    ""
  );
}

export function planImageTitle(image: PlanImageLike | null | undefined): string {
  return planImageCaption(image) || "正文插图";
}

export function normalizePlanImagePromptForAttr(prompt: unknown): string {
  return String(prompt || "")
    .replace(/\s+/g, " ")
    .trim();
}

export function planImageWidthPercent(image: PlanImageLike | null | undefined): number {
  return clampPreviewImageWidthPercent(
    image?.widthPercent ||
      image?.width_percent ||
      image?.displayWidthPercent ||
      image?.display_width_percent ||
      image?.imageWidthPercent ||
      image?.image_width_percent ||
      image?.width ||
      100
  );
}

export function imageWidthPercentFromSourceNode(node: unknown, fallback: unknown = 100): number {
  if (!isDomElement(node)) return clampPreviewImageWidthPercent(fallback);
  const blockWidth = String(node.getAttribute?.("data-image-width") || "").trim();
  if (blockWidth) return clampPreviewImageWidthPercent(blockWidth);
  const image = node.matches?.("img") ? node : node.querySelector?.("img");
  const imageElement = isDomElement(image) ? (image as HTMLElement) : null;
  const inlineWidth = String(imageElement?.style?.width || "").trim();
  const attrWidth = String(imageElement?.getAttribute?.("width") || "").trim();
  const percentMatch = inlineWidth.match(/^([\d.]+)%$/);
  if (percentMatch) return clampPreviewImageWidthPercent(percentMatch[1]);
  const attrPercentMatch = attrWidth.match(/^([\d.]+)%$/);
  if (attrPercentMatch) return clampPreviewImageWidthPercent(attrPercentMatch[1]);
  return clampPreviewImageWidthPercent(fallback);
}
