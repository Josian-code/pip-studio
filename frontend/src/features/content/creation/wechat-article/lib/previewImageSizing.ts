type ElementWithStyle = Element & {
  style: {
    left?: string | undefined;
    top?: string | undefined;
    width?: string | undefined;
  };
  offsetHeight?: number | undefined;
  offsetWidth?: number | undefined;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

export function clampPreviewImageWidthPercent(value: unknown): number {
  const numeric = Number(value);
  if (!Number.isFinite(numeric)) return 100;
  return Math.min(100, Math.max(20, Math.round(numeric / 5) * 5));
}

export function previewImageWidthPercentFromElement(image: unknown, block: unknown = null): number {
  if (!isDomElement(image)) return 100;
  const imageElement = image as ElementWithStyle;
  const inlineWidth = String(imageElement.style?.width || "").trim();
  const attrWidth = String(image.getAttribute("width") || "").trim();
  const percentMatch = inlineWidth.match(/^([\d.]+)%$/);
  if (percentMatch) return clampPreviewImageWidthPercent(percentMatch[1]);
  const pixelMatch = inlineWidth.match(/^([\d.]+)px$/) || attrWidth.match(/^([\d.]+)$/);
  const imageRect = image.getBoundingClientRect?.();
  const containerRect = (isDomElement(block) ? block : image.parentElement)?.getBoundingClientRect?.();
  const containerWidth = containerRect?.width || 0;
  if (pixelMatch && containerWidth > 0) {
    return clampPreviewImageWidthPercent((Number(pixelMatch[1]) / containerWidth) * 100);
  }
  if (imageRect?.width > 0 && containerWidth > 0) {
    return clampPreviewImageWidthPercent((imageRect.width / containerWidth) * 100);
  }
  return 100;
}

export function positionPreviewImageResizeControls(panel: unknown, block: unknown): void {
  if (!isDomElement(panel) || !isDomElement(block)) return;
  const panelElement = panel as ElementWithStyle;
  const doc = block.ownerDocument;
  const win = doc?.defaultView;
  const rect = block.getBoundingClientRect();
  const viewportWidth = win?.innerWidth || doc?.documentElement?.clientWidth || 0;
  const viewportHeight = win?.innerHeight || doc?.documentElement?.clientHeight || 0;
  const panelWidth = panelElement.offsetWidth || 280;
  const panelHeight = panelElement.offsetHeight || 44;
  const maxLeft = Math.max(8, viewportWidth - panelWidth - 8);
  const maxTop = Math.max(8, viewportHeight - panelHeight - 8);
  const left = Math.min(maxLeft, Math.max(8, rect.left + rect.width / 2 - panelWidth / 2));
  let top = rect.bottom + 10;
  if (top + panelHeight > viewportHeight - 8 && rect.top - panelHeight - 10 >= 8) {
    top = rect.top - panelHeight - 10;
  }
  panelElement.style.left = `${left}px`;
  panelElement.style.top = `${Math.min(maxTop, Math.max(8, top))}px`;
}
