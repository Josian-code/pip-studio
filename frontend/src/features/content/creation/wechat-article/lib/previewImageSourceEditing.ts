import { collectHtmlSourceLogicalBlocks, isHtmlSourceLogicalBlock } from "./htmlSourceBlocks";
import { imageSourceDescriptor, normalizedImageDescriptorText } from "./previewImageBlocks";
import { clampPreviewImageWidthPercent } from "./previewImageSizing";
import { removeMatchingImagePlaceholders } from "./htmlSourceEditing";
import type { PlanImageLike } from "../types/planImageTypes";

type ImageRemovalResult = {
  changed: boolean;
  html: string;
  remainingText: string;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

function sourcePlainText(node: unknown): string {
  if (!isDomElement(node)) return "";
  return String(node.textContent || "")
    .replace(/\s+/g, " ")
    .trim();
}

function normalizePlanSectionId(value: unknown): string {
  return String(value || "")
    .trim()
    .replace(/[^a-zA-Z0-9_-]+/g, "_")
    .replace(/^_+|_+$/g, "")
    .slice(0, 64);
}

function nodePlanSectionId(node: unknown): string {
  let current = node;
  while (isDomElement(current)) {
    const value = normalizePlanSectionId(current.getAttribute?.("data-plan-section-id"));
    if (value) return value;
    current = current.parentElement;
  }
  return "";
}

function locatorKey(value: unknown): string {
  return String(value || "")
    .toLowerCase()
    .replace(/<[^>]+>/g, " ")
    .replace(/[\s"'“”‘’《》【】（）()［］\u005b\u005d{}<>.,，。；;：:、!?！？·|/\\_-]+/g, "")
    .trim();
}

function locatorBigrams(value: unknown): Set<string> {
  const text = locatorKey(value);
  if (text.length < 2) return new Set();
  return new Set(Array.from({ length: text.length - 1 }, (_, index) => text.slice(index, index + 2)));
}

function scoreHeadingForImage(heading: Element | null | undefined, image: PlanImageLike | null | undefined): number {
  const headingText = locatorKey(heading?.textContent || "");
  if (!headingText) return 0;
  const candidates = [
    image?.sectionHeading,
    image?.section_heading,
    image?.sectionAnchor,
    image?.section_anchor,
    image?.heading,
    image?.goal,
  ]
    .map((item) => locatorKey(item))
    .filter((item) => item.length >= 3);
  let score = 0;
  candidates.forEach((candidate, index) => {
    if (headingText === candidate) score += index === 0 ? 120 : 72;
    else if (headingText.includes(candidate) || candidate.includes(headingText)) score += index === 0 ? 72 : 34;
    const headingBigrams = locatorBigrams(headingText);
    const candidateBigrams = locatorBigrams(candidate);
    if (!headingBigrams.size || !candidateBigrams.size) return;
    const overlap = Array.from(headingBigrams).filter((item) => candidateBigrams.has(item)).length;
    const ratio = overlap / Math.max(1, Math.min(headingBigrams.size, candidateBigrams.size));
    if (overlap >= 4 && ratio >= 0.42) score += Math.round(24 * ratio);
  });
  return score;
}

function findHeadingForPlanImage(
  wrapper: Element,
  image: PlanImageLike | null | undefined,
  sectionIndex: number
): Element | null {
  const headings = Array.from(wrapper.querySelectorAll("h2,h3"));
  if (!headings.length) return null;
  const sectionId = normalizePlanSectionId(
    image?.planSectionId ||
      image?.plan_section_id ||
      image?.sectionId ||
      image?.section_id ||
      image?.anchorId ||
      image?.anchor_id
  );
  if (sectionId) {
    const match = headings.find((heading) => nodePlanSectionId(heading) === sectionId);
    if (match) return match;
  }
  const scored = headings
    .map((heading) => ({ heading, score: scoreHeadingForImage(heading, image) }))
    .sort((left, right) => right.score - left.score);
  const topScored = scored[0];
  if (topScored && topScored.score >= 48) return topScored.heading;
  return headings[Math.min(Math.max(sectionIndex - 1, 0), headings.length - 1)] || null;
}

function anchorAfterHeading(heading: Element | null, paragraphIndex: number): Element | null {
  if (!heading) return null;
  let current: Element | null = heading;
  let seenParagraphs = 0;
  let anchor: Element | null = null;
  while (current) {
    current = current.nextElementSibling;
    if (!current) return anchor;
    if (!current || ["h2", "h3"].includes(String(current.tagName || "").toLowerCase())) break;
    if (String(current.tagName || "").toLowerCase() === "p" && sourcePlainText(current)) {
      seenParagraphs += 1;
      anchor = current;
      if (seenParagraphs >= paragraphIndex) break;
    } else if (!anchor && isHtmlSourceLogicalBlock(current)) {
      anchor = current;
    }
  }
  return anchor;
}

export function applyPreviewImageWidthToElement(image: unknown, widthPercent: unknown): void {
  if (!isDomElement(image)) return;
  const imageElement = image as HTMLElement;
  const width = clampPreviewImageWidthPercent(widthPercent);
  const block = image.closest?.("[data-generated-inline-image],[data-template-block='image'],figure,p,div");
  image.removeAttribute("width");
  imageElement.style.setProperty("width", `${width}%`);
  imageElement.style.setProperty("max-width", "100%");
  imageElement.style.setProperty("height", "auto");
  imageElement.style.setProperty("display", "block");
  imageElement.style.setProperty("margin-left", "auto");
  imageElement.style.setProperty("margin-right", "auto");
  block?.setAttribute?.("data-image-width", String(width));
}

export function htmlSourceWithImageWidthAtIndex(
  sourceHtml: unknown,
  sourceIndex: unknown,
  widthPercent: unknown
): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const target = collectHtmlSourceLogicalBlocks(wrapper)[Number(sourceIndex)] || null;
  if (!isDomElement(target) || !target.querySelector?.("img")) return String(sourceHtml || "");
  target.querySelectorAll("img").forEach((image) => applyPreviewImageWidthToElement(image, widthPercent));
  return wrapper.innerHTML.trim();
}

export function findInlineImageSourceNode(wrapper: Element | null | undefined, imageId: unknown): Element | null {
  const targetId = String(imageId || "").trim();
  if (!wrapper || !targetId) return null;
  const candidates = [
    ...(wrapper.getAttribute?.("data-image-id") ? [wrapper] : []),
    ...Array.from(wrapper.querySelectorAll("[data-image-id]")),
  ];
  const target = candidates.find((node) => String(node.getAttribute("data-image-id") || "").trim() === targetId);
  if (!target) return null;
  let node = target;
  while (node.parentElement && node.parentElement !== wrapper && !isHtmlSourceLogicalBlock(node)) {
    node = node.parentElement;
  }
  return isDomElement(node) ? node : target;
}

export function replaceInlineImageSourceById(sourceHtml: unknown, imageId: unknown, replacementHtml: unknown): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const target = findInlineImageSourceNode(wrapper, imageId);
  if (!target) return String(sourceHtml || "");
  const fragment = document.createElement("div");
  fragment.innerHTML = String(replacementHtml || "").trim();
  const nodes = Array.from(fragment.childNodes);
  if (!nodes.length) return String(sourceHtml || "");
  const replacementNode = nodes.find((node) => isDomElement(node)) || null;
  target.replaceWith(...nodes);
  if (isDomElement(replacementNode) && replacementNode.querySelector?.("img")) {
    removeMatchingImagePlaceholders(wrapper, imageSourceDescriptor(replacementNode), replacementNode);
  }
  return wrapper.innerHTML.trim();
}

export function htmlSourceWithImageWidthById(sourceHtml: unknown, imageId: unknown, widthPercent: unknown): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const target = findInlineImageSourceNode(wrapper, imageId);
  if (!target || !target.querySelector?.("img")) return String(sourceHtml || "");
  const width = clampPreviewImageWidthPercent(widthPercent);
  target.setAttribute("data-image-width", String(width));
  target.querySelectorAll("img").forEach((image) => applyPreviewImageWidthToElement(image, width));
  return wrapper.innerHTML.trim();
}

export function removeInlineImageSourceById(sourceHtml: unknown, imageId: unknown): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const target = findInlineImageSourceNode(wrapper, imageId);
  if (!target) return String(sourceHtml || "");
  target.remove();
  return wrapper.innerHTML.trim();
}

export function stripImageBlockMetadata(node: unknown): void {
  if (!isDomElement(node)) return;
  const previewImageHandles = Array.from(node.querySelectorAll("[data-preview-image-drag-handle]"));
  previewImageHandles.forEach((image) => {
    if (image.getAttribute("data-preview-image-drag-handle") !== "1") return;
    image.removeAttribute("data-preview-image-drag-handle");
    image.removeAttribute("draggable");
    if (image.getAttribute("title") === "拖动移动图片块") {
      image.removeAttribute("title");
    }
  });
  [
    "data-template-block",
    "data-generated-inline-image",
    "data-ai-inline-image-slot",
    "data-ww-source",
    "data-image-id",
    "data-image-prompt",
    "data-image-alt",
    "data-image-caption",
    "data-image-status",
    "data-preview-movable-image",
    "data-preview-image-drag-handle",
    "draggable",
    "title",
  ].forEach((attr) => node.removeAttribute(attr));
}

export function htmlSourceWithoutImagesAtIndex(sourceHtml: unknown, sourceIndex: unknown): ImageRemovalResult {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const numericIndex = Number(sourceIndex);
  if (!Number.isFinite(numericIndex)) {
    return { changed: false, html: String(sourceHtml || ""), remainingText: "" };
  }
  const target = collectHtmlSourceLogicalBlocks(wrapper)[numericIndex] || null;
  if (!isDomElement(target) || !target.querySelector?.("img")) {
    return { changed: false, html: String(sourceHtml || ""), remainingText: "" };
  }

  target.querySelectorAll("img").forEach((image) => image.remove());
  stripImageBlockMetadata(target);
  const remainingText = normalizedImageDescriptorText(target.textContent || "");
  if (!remainingText && !target.querySelector?.("svg,table,video,audio")) {
    target.remove();
  }

  return {
    changed: true,
    html: wrapper.innerHTML.trim(),
    remainingText,
  };
}

export function insertPlanImageAtPlannedPosition(
  sourceHtml: unknown,
  image: PlanImageLike | null | undefined,
  replacementHtml: unknown
): string {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const fragment = document.createElement("div");
  fragment.innerHTML = String(replacementHtml || "").trim();
  const nodes = Array.from(fragment.childNodes);
  if (!nodes.length) return String(sourceHtml || "");
  const insertedNode = nodes.find((node) => isDomElement(node)) || null;

  const sectionIndex = Math.max(1, Number(image?.sectionIndex || image?.section_index || 1) || 1);
  const paragraphIndex = Math.max(1, Number(image?.paragraphIndex || image?.paragraph_index || 1) || 1);

  const heading = findHeadingForPlanImage(wrapper, image, sectionIndex);
  let anchor = anchorAfterHeading(heading, paragraphIndex);

  if (!anchor) {
    const blocks = collectHtmlSourceLogicalBlocks(wrapper);
    anchor = blocks[blocks.length - 1] || null;
  }

  if (anchor?.parentNode) {
    anchor.after(...nodes);
  } else {
    wrapper.append(...nodes);
  }
  if (isDomElement(insertedNode) && insertedNode.querySelector?.("img")) {
    removeMatchingImagePlaceholders(wrapper, imageSourceDescriptor(insertedNode), insertedNode);
  }
  return wrapper.innerHTML.trim();
}
