import { contentPlanSectionHeading } from "./contentPlan";

interface PlanNavigationRecord {
  [key: string]: unknown;
}

type QueryableRoot = {
  querySelectorAll?: ((selectors: string) => ArrayLike<Element>) | undefined;
};

type PreviewPlanNavigationOptions = {
  sourceNodes?: unknown[] | undefined;
  nodeKey?: ((node: Element) => string) | undefined;
  doc?: QueryableRoot | null | undefined;
  exactOnly?: boolean | undefined;
  isGeneratedCover?: ((node: Element) => boolean) | undefined;
};

function isDomElement(node: unknown): node is Element {
  return Boolean(node && typeof node === "object" && (node as Node).nodeType === 1);
}

function asLooseObject(value: unknown): PlanNavigationRecord | null {
  return value && (typeof value === "object" || typeof value === "function") ? (value as PlanNavigationRecord) : null;
}

function propertyValue(value: unknown, key: string): unknown {
  return asLooseObject(value)?.[key];
}

function queryAll(root: unknown, selector: string): Element[] {
  const querySelectorAll = (root as QueryableRoot | null)?.querySelectorAll;
  if (typeof querySelectorAll !== "function") return [];
  return Array.from(querySelectorAll.call(root, selector) || []).filter(isDomElement);
}

function optionSourceNodes(options: PreviewPlanNavigationOptions): unknown[] {
  return Array.isArray(options.sourceNodes) ? options.sourceNodes : [];
}

export function visiblePreviewSectionHeadingNodes(doc: QueryableRoot | null | undefined): Element[] {
  if (!doc) return [];
  return queryAll(doc, "h2,h3").filter((node) => {
    if (!isDomElement(node)) return false;
    if (String(node.getAttribute("data-preview-source-role") || "") === "title") return false;
    if (String(node.getAttribute("data-plan-anchor-role") || "") === "component") return false;
    if (node.closest?.("[data-plan-anchor-role='component'],[data-template-block='cards']")) return false;
    const rect = node.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0;
  });
}

export function normalizePlanLocatorText(value: unknown): string {
  return String(value || "")
    .toLowerCase()
    .replace(/<[^>]+>/g, " ")
    .replace(/[第\d一二三四五六七八九十百千万]+[章节篇部分段条]/g, " ")
    .replace(/[\s"'“”‘’《》【】（）()［{}<>.,，。；;：:、!?！？·|/\\_-]+/g, "")
    .split("[")
    .join("")
    .split("]")
    .join("")
    .trim();
}

export function planLocatorChunks(value: unknown): string[] {
  const chunks = String(value || "")
    .split(/[\n\r，,。；;：:、!?！？|/]+/)
    .map((item) => normalizePlanLocatorText(item))
    .filter((item) => item.length >= 3 && !["自然段", "关键判断", "对比表", "要点组", "卡片组"].includes(item));
  return Array.from(new Set(chunks)).slice(0, 12);
}

export function planSectionLocatorParts(section: unknown): unknown[] {
  return [
    contentPlanSectionHeading(section, 0),
    propertyValue(section, "goal"),
    propertyValue(section, "evidenceAnchor"),
    propertyValue(section, "evidence_anchor"),
    propertyValue(section, "slotReason"),
    propertyValue(section, "slot_reason"),
  ].filter((item) => String(item || "").trim());
}

export function normalizePlanSectionId(value: unknown): string {
  return String(value || "")
    .trim()
    .replace(/[^a-zA-Z0-9_-]+/g, "_")
    .replace(/^_+|_+$/g, "")
    .slice(0, 64);
}

export function nodePlanSectionId(node: unknown): string {
  let current = node;
  while (isDomElement(current)) {
    const value = normalizePlanSectionId(current.getAttribute?.("data-plan-section-id"));
    if (value) return value;
    current = current.parentElement;
  }
  return "";
}

function isInlineImageNode(node: unknown): boolean {
  if (!isDomElement(node)) return false;
  const role = String(node.getAttribute?.("data-plan-anchor-role") || "").trim();
  if (["image", "video", "component"].includes(role)) return true;
  return Boolean(
    node.getAttribute?.("data-image-id") ||
    node.getAttribute?.("data-ai-inline-image-slot") ||
    node.getAttribute?.("data-generated-inline-image") ||
    node.getAttribute?.("data-plan-component-id") ||
    node.closest?.("[data-generated-inline-image],[data-ai-inline-image-slot],[data-image-id]")
  );
}

function isPlanNavigationAnchorNode(node: unknown): node is Element {
  if (!isDomElement(node) || isInlineImageNode(node)) return false;
  const role = String(node.getAttribute?.("data-plan-anchor-role") || "").trim();
  if (role && role !== "body") return false;
  if (String(node.getAttribute("data-preview-source-role") || "") === "title") return false;
  const rect = node.getBoundingClientRect();
  return rect.width > 0 && rect.height > 0;
}

function cssAttrValue(value: string): string {
  if (typeof globalThis.CSS !== "undefined" && typeof globalThis.CSS.escape === "function") {
    return globalThis.CSS.escape(value);
  }
  return String(value || "").replace(/["\\]/g, "\\$&");
}

export function previewPlanCandidateNodes(
  doc: QueryableRoot | null | undefined,
  options: PreviewPlanNavigationOptions = {}
): Element[] {
  if (!doc) return [];
  const sourceNodes = optionSourceNodes(options);
  const nodes = sourceNodes.length ? sourceNodes : queryAll(doc, "h2,h3,p,blockquote,li,table");
  const seen = new Set<string>();
  return nodes.filter((node): node is Element => {
    if (!isDomElement(node)) return false;
    if (isInlineImageNode(node)) return false;
    if (String(node.getAttribute("data-preview-source-role") || "") === "title") return false;
    const key = options.nodeKey?.(node) || `${node.tagName}:${node.textContent}`;
    if (seen.has(key)) return false;
    seen.add(key);
    const rect = node.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0 && normalizePlanLocatorText(node.textContent).length >= 3;
  });
}

export function scorePreviewNodeForPlanSection(node: unknown, section: unknown): number {
  const element = isDomElement(node) ? node : null;
  const nodeText = normalizePlanLocatorText(element?.textContent || "");
  if (!nodeText) return 0;
  const parts = planSectionLocatorParts(section);
  const headingText = normalizePlanLocatorText(parts[0]);
  const goalText = normalizePlanLocatorText(propertyValue(section, "goal") || "");
  const chunks = parts.flatMap((part) => planLocatorChunks(part));
  let score = 0;

  if (headingText && nodeText.includes(headingText)) score += 120;
  else if (headingText && headingText.includes(nodeText) && nodeText.length >= 5) score += 70;
  if (goalText && nodeText.includes(goalText)) score += 70;
  else if (goalText && goalText.includes(nodeText) && nodeText.length >= 8) score += 36;

  chunks.forEach((chunk) => {
    if (nodeText.includes(chunk)) {
      score += Math.min(30, 6 + chunk.length);
    }
  });

  const tagName = String(element?.tagName || "").toLowerCase();
  if (["h2", "h3", "h4"].includes(tagName) && headingText) score += 10;
  if (element?.closest?.("[data-ww-source='template-asset'],[data-template-asset-id]")) score += 4;
  return score;
}

export function findPreviewNodeForPlanSection(
  section: unknown,
  options: PreviewPlanNavigationOptions = {}
): Element | null {
  if (!section || typeof section !== "object") return null;
  const targetId = normalizePlanSectionId(
    propertyValue(section, "planSectionId") ||
      propertyValue(section, "plan_section_id") ||
      propertyValue(section, "sectionId") ||
      propertyValue(section, "section_id") ||
      propertyValue(section, "id")
  );
  if (targetId) {
    const sourceMatch = optionSourceNodes(options).find(
      (node) => nodePlanSectionId(node) === targetId && isPlanNavigationAnchorNode(node)
    );
    if (isDomElement(sourceMatch)) return sourceMatch;
    const attrMatch = queryAll(options.doc, `[data-plan-section-id="${cssAttrValue(targetId)}"]`).find((node) =>
      isPlanNavigationAnchorNode(node)
    );
    if (attrMatch) return attrMatch;
  }
  if (options.exactOnly) return null;
  const scored = previewPlanCandidateNodes(options.doc, options)
    .map((node) => ({ node, score: scorePreviewNodeForPlanSection(node, section) }))
    .filter((item) => item.score >= 24)
    .sort((left, right) => right.score - left.score);
  return scored[0]?.node || null;
}

export function isPreviewIntroCandidateNode(
  node: unknown,
  options: PreviewPlanNavigationOptions = {}
): node is Element {
  if (!isDomElement(node)) return false;
  if (options.isGeneratedCover?.(node)) return false;
  if (String(node.getAttribute("data-preview-source-role") || "") === "title") return false;
  if (String(node.getAttribute("data-preview-target") || "") === "title") return false;
  if (node.closest?.("[data-standard-tail='1'],[data-generated-inline-image]")) return false;
  const tagName = String(node.tagName || "").toLowerCase();
  if (/^h[1-6]$/.test(tagName) || ["table", "figure", "hr"].includes(tagName)) return false;
  if (node.querySelector?.("h1,h2,h3,[data-preview-source-role='title'],[data-preview-target='title']")) return false;
  return normalizePlanLocatorText(node.textContent).length >= 6;
}

export function previewIntroParagraphNode(
  doc: QueryableRoot | null | undefined,
  options: PreviewPlanNavigationOptions = {}
): Element | null {
  if (!doc) return null;
  const explicitLead = queryAll(doc, "[data-plan-anchor-role='lead']").find((node) => {
    if (!isDomElement(node)) return false;
    const rect = node.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0;
  });
  if (explicitLead) {
    if (isPreviewIntroCandidateNode(explicitLead, options)) return explicitLead;
    const leadChild = queryAll(explicitLead, "p,blockquote,li").find((node) =>
      isPreviewIntroCandidateNode(node, options)
    );
    if (leadChild) return leadChild;
    return explicitLead;
  }
  const sourceNodes = optionSourceNodes(options).filter((node): node is Element =>
    isPreviewIntroCandidateNode(node, options)
  );
  if (sourceNodes.length) return sourceNodes[0] || null;
  return queryAll(doc, "p,blockquote,li").find((node) => isPreviewIntroCandidateNode(node, options)) || null;
}
