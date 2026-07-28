export type ImageDescriptor = {
  number?: number | null | undefined;
  texts?: string[] | undefined;
};

type MovableImageOptions = {
  enabled?: unknown | undefined;
  getNodeIndex?: ((node: Element) => unknown) | undefined;
};

type PreviewDocumentLike = {
  body?: unknown | undefined;
  querySelectorAll?: ((selectors: string) => ArrayLike<Element>) | undefined;
};

const PREVIEW_IMAGE_DRAG_HANDLE_ATTR = "data-preview-image-drag-handle";
const PREVIEW_IMAGE_MOVE_TITLE = "拖动移动图片块";

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as Node).nodeType === 1);
}

function descriptorTexts(descriptor: ImageDescriptor | null | undefined): string[] {
  return Array.isArray(descriptor?.texts) ? descriptor.texts : [];
}

export function normalizedImageDescriptorText(value: unknown): string {
  return String(value || "")
    .replace(/\s+/g, " ")
    .trim();
}

function isUsefulImageDescriptor(value: unknown): boolean {
  const normalized = normalizedImageDescriptorText(value);
  if (normalized.length < 8) return false;
  return !["配图", "正文配图", "AI配图", "AI 配图", "图片"].includes(normalized);
}

function imagePlaceholderInfoFromText(value: unknown): { number: number; body: string } | null {
  const normalized = normalizedImageDescriptorText(value);
  const match = normalized.match(/^(?:\[|【)\s*图片\s*(\d+)\s*[：:]\s*(.+?)\s*(?:\]|】)$/);
  if (!match) return null;
  return {
    number: Number(match[1]),
    body: normalizedImageDescriptorText(match[2]),
  };
}

function isInlineImagePlaceholderBlock(node: unknown): node is Element {
  if (!isDomElement(node) || node.querySelector("img,svg,table")) return false;
  const tagName = String(node.tagName || "").toLowerCase();
  if (!["p", "section", "div"].includes(tagName)) return false;
  const text = normalizedImageDescriptorText(node.textContent || "");
  return Boolean(imagePlaceholderInfoFromText(text) || node.classList?.contains("img-placeholder"));
}

function imageSourcePlaceholderNumber(node: unknown): number | null {
  if (!isDomElement(node)) return null;
  const imageId = String(
    node.getAttribute?.("data-image-id") ||
      node.querySelector?.("[data-image-id]")?.getAttribute?.("data-image-id") ||
      ""
  ).trim();
  if (!imageId) return null;
  const match = imageId.match(/^img[_-]?(\d+)$/i) || imageId.match(/(?:^|[_-])img[_-]?(\d+)(?:$|[_-])/i);
  return match ? Number(match[1]) : null;
}

export function imageSourceDescriptor(node: unknown): ImageDescriptor {
  const element = isDomElement(node) ? node : null;
  const image = element?.querySelector?.("img") || null;
  const alt = normalizedImageDescriptorText(image?.getAttribute?.("alt") || "");
  const caption = normalizedImageDescriptorText(element?.querySelector?.("figcaption,span")?.textContent || "");
  return {
    number: imageSourcePlaceholderNumber(element),
    texts: [alt, caption].filter((item, index, list) => isUsefulImageDescriptor(item) && list.indexOf(item) === index),
  };
}

function imagePlaceholderMatchesDescriptor(node: unknown, descriptor: ImageDescriptor | null | undefined): boolean {
  if (!isInlineImagePlaceholderBlock(node)) return false;
  const info = imagePlaceholderInfoFromText(node.textContent || "");
  if (!info) return false;
  if (Number.isFinite(descriptor?.number) && info.number === descriptor?.number) return true;
  return descriptorTexts(descriptor).some((text) => info.body.includes(text) || text.includes(info.body));
}

export function removeMatchingImagePlaceholdersFromBlocks(
  blocks: unknown,
  descriptor: ImageDescriptor | null | undefined,
  excludedNode: Element | null = null
): number {
  if (!Number.isFinite(descriptor?.number) && !descriptorTexts(descriptor).length) return 0;
  const placeholderTargets = new Set<Element>();
  (Array.isArray(blocks) ? blocks : Array.from((blocks as ArrayLike<unknown>) || [])).forEach((block) => {
    if (!isDomElement(block)) return;
    if (block === excludedNode || excludedNode?.contains?.(block) || block.contains?.(excludedNode)) return;
    if (imagePlaceholderMatchesDescriptor(block, descriptor)) {
      placeholderTargets.add(block);
    }
  });
  placeholderTargets.forEach((block) => block.remove());
  return placeholderTargets.size;
}

function previewNodeHasNestedIndexedImage(node: unknown): boolean {
  if (!isDomElement(node)) return false;
  return Array.from(node.querySelectorAll?.("[data-preview-source-index], [data-preview-block-index]") || []).some(
    (child) => child !== node && child.querySelector?.("img")
  );
}

function clearPreviewImageDragHandles(node: Element): void {
  node.querySelectorAll("img").forEach((image) => {
    if (image.getAttribute(PREVIEW_IMAGE_DRAG_HANDLE_ATTR) !== "1") return;
    image.removeAttribute(PREVIEW_IMAGE_DRAG_HANDLE_ATTR);
    image.removeAttribute("draggable");
    if (image.getAttribute("title") === PREVIEW_IMAGE_MOVE_TITLE) {
      image.removeAttribute("title");
    }
  });
}

export function syncPreviewMovableImageBlocks(
  doc: PreviewDocumentLike | null | undefined,
  options: MovableImageOptions = {}
): void {
  if (!doc?.body) return;
  const sourceNodes = Array.from(doc.querySelectorAll?.("[data-preview-source-index]") || []);
  const candidates = sourceNodes.length
    ? sourceNodes
    : Array.from(doc.querySelectorAll?.("[data-preview-block-index]") || []);
  candidates.forEach((node) => {
    if (!isDomElement(node)) return;
    const canMove =
      Boolean(options.enabled) &&
      Number.isFinite(Number(options.getNodeIndex?.(node))) &&
      Boolean(node.querySelector("img")) &&
      !previewNodeHasNestedIndexedImage(node);
    if (!canMove) {
      clearPreviewImageDragHandles(node);
      node.removeAttribute("data-preview-movable-image");
      node.removeAttribute("draggable");
      if (node.getAttribute("title") === PREVIEW_IMAGE_MOVE_TITLE) {
        node.removeAttribute("title");
      }
      return;
    }
    node.setAttribute("data-preview-movable-image", "1");
    node.removeAttribute("draggable");
    if (node.getAttribute("title") === PREVIEW_IMAGE_MOVE_TITLE) {
      node.removeAttribute("title");
    }
    node.querySelectorAll("img").forEach((image) => {
      image.setAttribute(PREVIEW_IMAGE_DRAG_HANDLE_ATTR, "1");
      image.setAttribute("draggable", "true");
      image.setAttribute("title", PREVIEW_IMAGE_MOVE_TITLE);
    });
  });
}
