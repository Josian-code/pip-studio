const PREVIEW_QUALITY_STYLE_ID = "pip-preview-quality-style";
export const PREVIEW_QUALITY_MARK_CLASS = "pip-preview-ai-mark";

const PREVIEW_QUALITY_LEVELS = ["human", "likely_human", "suspect", "ai"] as const;

type PreviewQualityLevel = (typeof PREVIEW_QUALITY_LEVELS)[number];

interface PreviewQualityMark {
  level?: string | undefined;
  label?: string | undefined;
  reason?: string | undefined;
}

interface PreviewQualityOptions {
  enabled?: boolean | undefined;
  marks?: PreviewQualityMark[] | undefined;
}

function isDomElement(node: unknown): node is Element {
  return Boolean(node && (node as Node).nodeType === 1);
}

function ensurePreviewQualityStyles(doc: Document | null | undefined) {
  if (!doc?.head || doc.getElementById(PREVIEW_QUALITY_STYLE_ID)) return;
  const style = doc.createElement("style");
  style.id = PREVIEW_QUALITY_STYLE_ID;
  style.textContent = `
    .${PREVIEW_QUALITY_MARK_CLASS} {
      border-radius: 10px !important;
      box-decoration-break: clone;
      -webkit-box-decoration-break: clone;
      transition: background-color .18s ease, box-shadow .18s ease;
    }
    .${PREVIEW_QUALITY_MARK_CLASS}--human,
    .${PREVIEW_QUALITY_MARK_CLASS}--likely_human {
      background: rgba(224, 248, 214, .42) !important;
      box-shadow: 0 0 0 4px rgba(224, 248, 214, .42) !important;
    }
    .${PREVIEW_QUALITY_MARK_CLASS}--suspect {
      background: rgba(255, 241, 207, .52) !important;
      box-shadow: 0 0 0 4px rgba(255, 241, 207, .52) !important;
    }
    .${PREVIEW_QUALITY_MARK_CLASS}--ai {
      background: rgba(255, 227, 227, .62) !important;
      box-shadow: 0 0 0 4px rgba(255, 227, 227, .62) !important;
    }
  `;
  doc.head.appendChild(style);
}

function qualityMarkForNode(marks: PreviewQualityMark[], nodeIndex: number, nodeCount: number) {
  if (!Array.isArray(marks) || !marks.length || nodeCount <= 0) return null;
  if (marks.length >= nodeCount) {
    return marks[nodeIndex] || null;
  }
  const mappedIndex = Math.min(marks.length - 1, Math.floor((nodeIndex * marks.length) / nodeCount));
  return marks[mappedIndex] || null;
}

function previewQualityTargetNodes(doc: Document | null | undefined) {
  if (!doc?.body) return [];
  const hasQualityText = (node: Element) => {
    if (!isDomElement(node)) return false;
    if (node.closest?.("table, pre, code, [data-standard-tail='1'], [data-preview-source-role='title']")) return false;
    const text = String(node.textContent || "").replace(/\s+/g, "");
    return text.length >= 8;
  };
  const sourceNodes = Array.from(doc.body.querySelectorAll("[data-preview-source-index], [data-preview-block-index]"))
    .filter(hasQualityText)
    .filter((node, _index, allNodes) => !allNodes.some((other) => other !== node && other.contains?.(node)));
  if (sourceNodes.length) return sourceNodes;
  return Array.from(doc.body.querySelectorAll("p, li, blockquote, h2, h3, h4")).filter((node) => {
    if (!hasQualityText(node)) return false;
    return !node.querySelector?.("p, li, blockquote, h2, h3, h4");
  });
}

export function hasPreviewQualityMark(node: unknown) {
  return Boolean(
    isDomElement(node) &&
    (node.classList.contains(PREVIEW_QUALITY_MARK_CLASS) || node.hasAttribute("data-preview-ai-mark"))
  );
}

export function removePreviewQualityMarkState(node: unknown) {
  if (!isDomElement(node)) return;
  node.classList.remove(
    PREVIEW_QUALITY_MARK_CLASS,
    ...PREVIEW_QUALITY_LEVELS.map((level) => `${PREVIEW_QUALITY_MARK_CLASS}--${level}`)
  );
  node.removeAttribute("data-preview-ai-mark");
  node.removeAttribute("title");
}

export function clearPreviewQualityMarks(doc: Document | null | undefined) {
  if (!doc?.body) return;
  Array.from(doc.body.querySelectorAll(`.${PREVIEW_QUALITY_MARK_CLASS}`)).forEach((node) => {
    removePreviewQualityMarkState(node);
  });
}

export function applyPreviewQualityMarks(doc: Document | null | undefined, options: PreviewQualityOptions = {}) {
  if (!doc?.body) return;
  clearPreviewQualityMarks(doc);
  const marks = Array.isArray(options.marks) ? options.marks : [];
  if (!options.enabled || !marks.length) return;
  ensurePreviewQualityStyles(doc);
  const nodes = previewQualityTargetNodes(doc);
  nodes.forEach((node, index) => {
    const mark = qualityMarkForNode(marks, index, nodes.length);
    if (!mark) return;
    const level = PREVIEW_QUALITY_LEVELS.includes(mark.level as PreviewQualityLevel)
      ? (mark.level as PreviewQualityLevel)
      : "suspect";
    node.classList.add(PREVIEW_QUALITY_MARK_CLASS, `${PREVIEW_QUALITY_MARK_CLASS}--${level}`);
    node.setAttribute("data-preview-ai-mark", level);
    node.setAttribute("title", `${mark.label || "AI 味标记"}：${mark.reason || "暂无原因"}`);
  });
}
