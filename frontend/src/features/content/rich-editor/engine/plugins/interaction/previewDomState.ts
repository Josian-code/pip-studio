import { richEditorHeadingTags } from "../../base/tools/blockFormatTool";

export const PREVIEW_ANNOTATION_ATTRS: string[] = [
  "data-preview-block-index",
  "data-preview-block-count",
  "data-preview-block-kind",
  "data-preview-source-index",
  "data-preview-source-count",
  "data-preview-source-kind",
  "data-preview-source-role",
  "data-preview-target",
];

const PREVIEW_QUALITY_MARK_CLASS = "pip-preview-ai-mark";
const PREVIEW_QUALITY_LEVELS = ["human", "likely_human", "suspect", "ai"];

type PreviewDomStateOptions = {
  activeBlockIndex?: unknown | undefined;
  activeNodeKey?: string | undefined;
  hoverNodeKey?: string | undefined;
  interactiveSelector?: string | undefined;
  nodeIndex?: ((node: Element) => unknown) | undefined;
  nodeKey?: ((node: Element) => string) | undefined;
  pointerActive?: boolean | undefined;
  resolveNode?: ((node: Element | null) => unknown) | undefined;
  sourceKind?: string | undefined;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as { nodeType?: unknown }).nodeType === 1);
}

function removeEmptyClassAttr(node: Element): void {
  if (!String(node?.getAttribute?.("class") || "").trim()) {
    node.removeAttribute("class");
  }
}

function removePreviewQualityMarkState(node: unknown): void {
  if (!isDomElement(node)) return;
  node.classList.remove(
    PREVIEW_QUALITY_MARK_CLASS,
    ...PREVIEW_QUALITY_LEVELS.map((level) => `${PREVIEW_QUALITY_MARK_CLASS}--${level}`)
  );
  node.removeAttribute("data-preview-ai-mark");
  node.removeAttribute("title");
}

function hasPreviewQualityMark(node: unknown): boolean {
  return Boolean(
    isDomElement(node) &&
    (node.classList.contains(PREVIEW_QUALITY_MARK_CLASS) || node.hasAttribute("data-preview-ai-mark"))
  );
}

export function stripPreviewEditingAttrs<T>(root: T): T {
  if (!isDomElement(root)) return root;
  const nodes = [root, ...root.querySelectorAll("*")];
  nodes.forEach((node) => {
    const hadQualityMark = hasPreviewQualityMark(node);
    [...PREVIEW_ANNOTATION_ATTRS, "data-preview-ai-mark", "contenteditable", "spellcheck"].forEach((attr) =>
      node.removeAttribute(attr)
    );
    node.classList.remove("is-preview-active", "is-preview-hover", "is-preview-inline-editing");
    if (hadQualityMark) {
      removePreviewQualityMarkState(node);
    }
    removeEmptyClassAttr(node);
  });
  return root;
}

export function stripPreviewTransientState<T>(root: T): T {
  if (!isDomElement(root)) return root;
  const nodes = [root, ...root.querySelectorAll("*")];
  nodes.forEach((node) => {
    node.classList.remove("is-preview-active", "is-preview-hover", "is-preview-inline-editing");
    node.removeAttribute("contenteditable");
    node.removeAttribute("spellcheck");
    removeEmptyClassAttr(node);
  });
  return root;
}

export function clearPreviewDocumentInteractionState(doc: Document | null | undefined): void {
  if (!doc?.body) return;
  stripPreviewTransientState(doc.body);
  doc.defaultView?.getSelection?.()?.removeAllRanges();
  const activeElement = doc.activeElement;
  if (typeof (activeElement as { blur?: unknown } | null)?.blur === "function") {
    (activeElement as unknown as { blur: () => void }).blur();
  }
}

export function previewSourceKindForTag(tagName: unknown): string {
  const normalized = String(tagName || "").toLowerCase();
  if (richEditorHeadingTags.includes(normalized)) return "heading";
  if (normalized === "blockquote") return "quote";
  if (normalized === "ul" || normalized === "ol") return "list";
  if (normalized === "pre") return "code";
  if (normalized === "table") return "table";
  if (normalized === "hr") return "divider";
  return "body";
}

export function previewInteractiveTargetFromEvent(event: unknown, options: PreviewDomStateOptions = {}): unknown {
  const target = event && typeof event === "object" && "target" in event ? event.target : null;
  if (!target || typeof (target as Element).closest !== "function") return null;
  const selector = options.interactiveSelector || "[data-preview-source-index], [data-preview-block-index]";
  const matchedTarget = (target as Element).closest(selector);
  return options.resolveNode?.(matchedTarget) || matchedTarget;
}

export function resolvePreviewInteractiveNode(node: unknown, options: PreviewDomStateOptions = {}): Element | null {
  if (!isDomElement(node)) return null;
  const resolved = options.resolveNode?.(node) || node;
  return isDomElement(resolved) ? resolved : null;
}

export function uniquePreviewInteractiveNodes(
  doc: Pick<Document, "querySelectorAll"> | null | undefined,
  options: PreviewDomStateOptions = {}
): Element[] {
  if (!doc) return [];
  const selector = options.interactiveSelector || "[data-preview-source-index], [data-preview-block-index]";
  const nodes: Element[] = [];
  const seen = new Set();
  doc.querySelectorAll(selector).forEach((node) => {
    const resolved = resolvePreviewInteractiveNode(node, options);
    if (!isDomElement(resolved)) return;
    const key = options.nodeKey?.(resolved) || `${String(resolved.tagName || "").toLowerCase()}:${nodes.length}`;
    if (seen.has(key)) return;
    seen.add(key);
    nodes.push(resolved);
  });
  return nodes;
}

export function applyPreviewHoverClass(
  doc: Pick<Document, "querySelectorAll"> | null | undefined,
  options: PreviewDomStateOptions = {}
): void {
  if (!doc) return;
  doc.querySelectorAll(".is-preview-hover").forEach((node) => node.classList.remove("is-preview-hover"));
  uniquePreviewInteractiveNodes(doc, options).forEach((node) => {
    const key = options.nodeKey?.(node) || "";
    if (options.pointerActive && options.hoverNodeKey && key && key === options.hoverNodeKey) {
      node.classList.add("is-preview-hover");
    }
  });
}

export function applyPreviewActiveClass(
  doc: Pick<Document, "querySelectorAll"> | null | undefined,
  options: PreviewDomStateOptions = {}
): void {
  if (!doc) return;
  doc.querySelectorAll(".is-preview-active").forEach((node) => node.classList.remove("is-preview-active"));
  uniquePreviewInteractiveNodes(doc, options).forEach((node) => {
    if (!options.pointerActive) return;
    const index = options.nodeIndex?.(node);
    const key = options.nodeKey?.(node) || "";
    const activeByKey = Boolean(options.activeNodeKey && key && key === options.activeNodeKey);
    const activeByIndex =
      !options.activeNodeKey && Number.isFinite(Number(index)) && Number(index) === Number(options.activeBlockIndex);
    if (activeByKey || activeByIndex) {
      node.classList.add("is-preview-active");
    }
  });
}

export function preservePreviewAnnotationAttrs<T>(source: unknown, target: T, options: PreviewDomStateOptions = {}): T {
  if (!isDomElement(source) || !isDomElement(target)) return target;
  PREVIEW_ANNOTATION_ATTRS.forEach((attr) => {
    const value = source.getAttribute(attr);
    if (value !== null && !target.hasAttribute(attr)) {
      target.setAttribute(attr, value);
    }
  });
  const kind = options.sourceKind || previewSourceKindForTag(target.tagName);
  if (target.hasAttribute("data-preview-source-kind")) {
    target.setAttribute("data-preview-source-kind", kind);
  }
  if (target.hasAttribute("data-preview-block-kind")) {
    target.setAttribute("data-preview-block-kind", String(target.tagName || kind).toLowerCase());
  }
  return target;
}
