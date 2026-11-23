import { CONTENT_PLAN_COMPONENT_LABELS, CONTENT_PLAN_ELEMENT_LABELS } from "../config";
import { clampPreviewImageWidthPercent } from "./previewImageSizing";

interface ContentPlanRecord {
  [key: string]: unknown;
}

const HTML_ENTITY_FALLBACKS: Record<string, string> = {
  amp: "&",
  gt: ">",
  hellip: "...",
  ldquo: "“",
  lsquo: "‘",
  lt: "<",
  mdash: "—",
  nbsp: " ",
  ndash: "–",
  quot: '"',
  rdquo: "”",
  rsquo: "’",
};

function asRecord(value: unknown): ContentPlanRecord | null {
  return value && typeof value === "object" ? (value as ContentPlanRecord) : null;
}

function normalizeWebSearch(value: unknown) {
  const search = asRecord(value);
  if (!search || typeof search["completed"] !== "boolean") return null;
  const sources: { title: string; url: string }[] = [];
  if (search["completed"] && Array.isArray(search["sources"])) {
    for (const entry of search["sources"].slice(0, 32)) {
      const source = asRecord(entry);
      if (!source || typeof source["url"] !== "string" || source["url"].length > 2048) continue;
      try {
        const url = new URL(source["url"]);
        if (!["http:", "https:"].includes(url.protocol) || url.username || url.password) continue;
        sources.push({ title: typeof source["title"] === "string" ? source["title"].slice(0, 512) : url.hostname, url: url.href });
      } catch { /* 不把无效或可执行地址显示为检索来源。 */ }
    }
  }
  return { completed: search["completed"], sources };
}

function firstField(source: unknown, ...keys: string[]): unknown {
  const record = asRecord(source);
  if (!record) return undefined;
  for (const key of keys) {
    const value = record[key];
    if (value !== undefined && value !== null && String(value).trim() !== "") {
      return value;
    }
  }
  return undefined;
}

function decodeHtmlText(value: unknown): string {
  const raw = String(value || "");
  if (!raw) return "";
  if (typeof document !== "undefined") {
    const textarea = document.createElement("textarea");
    textarea.innerHTML = raw;
    return textarea.value;
  }
  return raw.replace(/&(#\d+|#x[0-9a-f]+|[a-z]+);/gi, (entity, name: string) => {
    const key = String(name || "").toLowerCase();
    if (key.startsWith("#x")) {
      const codePoint = Number.parseInt(key.slice(2), 16);
      return Number.isFinite(codePoint) ? String.fromCodePoint(codePoint) : entity;
    }
    if (key.startsWith("#")) {
      const codePoint = Number.parseInt(key.slice(1), 10);
      return Number.isFinite(codePoint) ? String.fromCodePoint(codePoint) : entity;
    }
    return HTML_ENTITY_FALLBACKS[key] || entity;
  });
}

function cleanContentPlanText(value: unknown): string {
  return decodeHtmlText(value)
    .replace(/<[^>]+>/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function contentPlanTextValue(value: unknown): string {
  if (value == null) return "";
  const objectValue = asRecord(value);
  if (objectValue) {
    return contentPlanTextValue(
      objectValue["goal"] || objectValue["text"] || objectValue["value"] || objectValue["desc"] || objectValue["title"]
    );
  }
  return cleanContentPlanText(value);
}

function compactComparablePlanText(value: unknown): string {
  return contentPlanTextValue(value)
    .replace(/(?:\.{3}|…)+$/g, "")
    .replace(/\s+/g, "")
    .trim();
}

function isDuplicatePlanText(left: unknown, right: unknown): boolean {
  const a = compactComparablePlanText(left);
  const b = compactComparablePlanText(right);
  return Boolean(a && b && (a === b || a.startsWith(b) || b.startsWith(a)));
}

export function normalizeContentPlan(plan: unknown): ContentPlanRecord | null {
  const rawPlan = asRecord(plan);
  if (!rawPlan) return null;
  const visualPlan = normalizeContentPlanVisualPlan(rawPlan);
  const componentPlan = normalizeContentPlanComponentPlan(rawPlan);
  const leadAngle = contentPlanLeadText(rawPlan);
  const rawSections = firstField(rawPlan, "sections");
  const sections = Array.isArray(rawSections)
    ? rawSections
        .map((section, index) => {
          const rawSection = asRecord(section) || {};
          const goal = contentPlanTextValue(rawSection["goal"]);
          const evidenceAnchor = contentPlanTextValue(firstField(rawSection, "evidenceAnchor", "evidence_anchor"));
          return {
            planSectionId: String(
              firstField(rawSection, "planSectionId", "plan_section_id", "sectionId", "section_id", "id") || ""
            ).trim(),
            planSectionIndex: Number(firstField(rawSection, "planSectionIndex", "plan_section_index") || index + 1),
            heading: contentPlanTextValue(rawSection["heading"]),
            goal,
            evidenceAnchor: isDuplicatePlanText(goal, evidenceAnchor) ? "" : evidenceAnchor,
            suggestedElement:
              contentPlanTextValue(firstField(rawSection, "suggestedElement", "suggested_element") || "paragraph") ||
              "paragraph",
            slotReason: contentPlanTextValue(firstField(rawSection, "slotReason", "slot_reason")),
          };
        })
        .filter((section) => section.heading || section.goal)
    : [];
  const rawSummaryPoints = firstField(rawPlan, "summaryPoints", "summary_points");
  const summaryPoints = Array.isArray(rawSummaryPoints)
    ? rawSummaryPoints.map((item) => contentPlanTextValue(item)).filter(Boolean)
    : [];
  const normalized: ContentPlanRecord = {
    webSearch: normalizeWebSearch(rawPlan["webSearch"]),
    coreThesis: contentPlanTextValue(firstField(rawPlan, "coreThesis", "core_thesis")),
    readerPayoff: contentPlanTextValue(firstField(rawPlan, "readerPayoff", "reader_payoff")),
    avoidPattern: contentPlanTextValue(firstField(rawPlan, "avoidPattern", "avoid_pattern")),
    contentTension: contentPlanTextValue(firstField(rawPlan, "contentTension", "content_tension")),
    componentPrinciple: contentPlanTextValue(firstField(rawPlan, "componentPrinciple", "component_principle")),
    leadAngle,
    summaryPoints,
    componentPlan,
    visualPlan,
    sections,
  };
  const hasStrategy = [
    "coreThesis",
    "readerPayoff",
    "avoidPattern",
    "leadAngle",
    "contentTension",
    "componentPrinciple",
  ].some((key) => String(normalized[key] || "").trim());
  return hasStrategy || summaryPoints.length || sections.length || Boolean(componentPlan) || Boolean(visualPlan)
    ? normalized
    : null;
}

export function contentPlanLeadText(plan: unknown): string {
  const rawPlan = asRecord(plan);
  if (!rawPlan) return "";
  const openingSection = asRecord(firstField(rawPlan, "openingSection", "opening_section")) || {};
  const editorBrief = asRecord(firstField(rawPlan, "editorBrief", "editor_brief"));
  const candidates = [
    firstField(rawPlan, "leadAngle", "lead_angle"),
    firstField(rawPlan, "openingMove", "opening_move"),
    openingSection["goal"],
    firstField(openingSection, "evidenceAnchor", "evidence_anchor"),
    firstField(openingSection, "slotReason", "slot_reason"),
    firstField(editorBrief, "openingMove", "opening_move"),
  ];
  return candidates.map((item) => contentPlanTextValue(item)).find(Boolean) || "";
}

export function normalizeContentPlanVisualPlan(plan: unknown): ContentPlanRecord | null {
  const rawPlan = asRecord(plan);
  const editorBrief = asRecord(firstField(rawPlan, "editorBrief", "editor_brief"));
  const visualContract = asRecord(firstField(editorBrief, "visualContract", "visual_contract"));
  const rawCandidate =
    firstField(rawPlan, "visualPlan", "visual_plan") ||
    firstField(editorBrief, "visualPlan", "visual_plan") ||
    firstField(visualContract, "visualPlan", "visual_plan") ||
    null;
  const raw = asRecord(rawCandidate);
  if (!raw) return null;
  const images = Array.isArray(raw["images"])
    ? raw["images"]
        .map((image, index) => {
          const rawImage = asRecord(image) || {};
          return {
            imageId: String(firstField(rawImage, "imageId", "image_id", "id") || `img_${index + 1}`).trim(),
            prompt: String(
              firstField(rawImage, "prompt", "imagePrompt", "image_prompt", "generationPrompt", "generation_prompt") ||
                ""
            ).trim(),
            widthPercent: clampPreviewImageWidthPercent(
              firstField(
                rawImage,
                "widthPercent",
                "width_percent",
                "displayWidthPercent",
                "display_width_percent",
                "imageWidthPercent",
                "image_width_percent",
                "width"
              ) || 100
            ),
            planSectionId: String(
              firstField(
                rawImage,
                "planSectionId",
                "plan_section_id",
                "sectionId",
                "section_id",
                "anchorId",
                "anchor_id"
              ) || ""
            ).trim(),
            sectionHeading: String(firstField(rawImage, "sectionHeading", "section_heading") || "").trim(),
            sectionAnchor: String(firstField(rawImage, "sectionAnchor", "section_anchor") || "").trim(),
            sectionIndex: Number(
              firstField(
                rawImage,
                "insertAfterSectionIndex",
                "insert_after_section_index",
                "sectionIndex",
                "section_index",
                "afterSectionIndex",
                "after_section_index"
              ) || 0
            ),
            paragraphIndex: Number(
              firstField(
                rawImage,
                "insertAfterParagraphIndex",
                "insert_after_paragraph_index",
                "afterParagraphIndex",
                "after_paragraph_index",
                "paragraphIndex",
                "paragraph_index"
              ) || 0
            ),
          };
        })
        .filter((image) => image.prompt)
    : [];
  const enabled = Boolean(raw["enabled"] || images.length);
  if (!enabled && !String(firstField(raw, "skipReason", "skip_reason") || "").trim()) return null;
  return {
    enabled,
    count: Number(raw["count"] || images.length || 0),
    decisionReason: String(firstField(raw, "decisionReason", "decision_reason", "reason") || "").trim(),
    skipReason: String(firstField(raw, "skipReason", "skip_reason") || "").trim(),
    images,
  };
}

export function normalizeContentPlanComponentPlan(plan: unknown): ContentPlanRecord | null {
  const rawPlan = asRecord(plan);
  const editorBrief = asRecord(firstField(rawPlan, "editorBrief", "editor_brief"));
  const visualContract = asRecord(firstField(editorBrief, "visualContract", "visual_contract"));
  const rawCandidate =
    firstField(rawPlan, "componentPlan", "component_plan") ||
    firstField(editorBrief, "componentPlan", "component_plan") ||
    firstField(visualContract, "componentPlan", "component_plan") ||
    null;
  const raw = asRecord(rawCandidate);
  if (!raw) return null;
  const rawItems = Array.isArray(raw["items"])
    ? raw["items"]
    : Array.isArray(raw["components"])
      ? raw["components"]
      : Array.isArray(raw["component_slots"])
        ? raw["component_slots"]
        : [];
  const items = rawItems
    .map((component, index) => {
      const rawComponent = asRecord(component) || {};
      return {
        componentId: String(
          firstField(rawComponent, "componentId", "component_id", "id", "slotId", "slot_id") || `cmp_${index + 1}`
        ).trim(),
        componentType: normalizeContentPlanComponentType(
          firstField(
            rawComponent,
            "componentType",
            "component_type",
            "semanticType",
            "semantic_type",
            "elementType",
            "element_type",
            "type"
          )
        ),
        title: String(rawComponent["title"] || rawComponent["heading"] || rawComponent["name"] || "").trim(),
        contentGoal: String(firstField(rawComponent, "contentGoal", "content_goal", "goal", "reason") || "").trim(),
        planSectionId: String(
          firstField(
            rawComponent,
            "planSectionId",
            "plan_section_id",
            "sectionId",
            "section_id",
            "anchorId",
            "anchor_id"
          ) || ""
        ).trim(),
        sectionHeading: String(firstField(rawComponent, "sectionHeading", "section_heading") || "").trim(),
        sectionAnchor: String(firstField(rawComponent, "sectionAnchor", "section_anchor") || "").trim(),
        sectionIndex: Number(
          firstField(
            rawComponent,
            "insertAfterSectionIndex",
            "insert_after_section_index",
            "sectionIndex",
            "section_index",
            "afterSectionIndex",
            "after_section_index"
          ) || 0
        ),
        paragraphIndex: Number(
          firstField(
            rawComponent,
            "insertAfterParagraphIndex",
            "insert_after_paragraph_index",
            "afterParagraphIndex",
            "after_paragraph_index",
            "paragraphIndex",
            "paragraph_index"
          ) || 0
        ),
        templateComponentType: String(
          firstField(rawComponent, "templateComponentType", "template_component_type") || ""
        ).trim(),
        templateComponentName: String(
          firstField(rawComponent, "templateComponentName", "template_component_name") || ""
        ).trim(),
        componentMatchReason: String(
          firstField(
            rawComponent,
            "componentMatchReason",
            "component_match_reason",
            "templateComponentReason",
            "template_component_reason"
          ) || ""
        ).trim(),
      };
    })
    .filter((component) => component.componentId && component.componentType);
  const enabled = Boolean(raw["enabled"] || items.length);
  if (!enabled && !String(firstField(raw, "skipReason", "skip_reason") || "").trim()) return null;
  return {
    enabled,
    count: Number(raw["count"] || items.length || 0),
    decisionReason: String(firstField(raw, "decisionReason", "decision_reason", "reason") || "").trim(),
    skipReason: String(firstField(raw, "skipReason", "skip_reason") || "").trim(),
    items,
  };
}

export function contentPlanImagePositionLabel(image: unknown): string {
  const rawImage = asRecord(image);
  const sectionIndex = Number(firstField(rawImage, "sectionIndex", "section_index") || 0);
  const paragraphIndex = Number(firstField(rawImage, "paragraphIndex", "paragraph_index") || 0);
  const section = Number.isFinite(sectionIndex) && sectionIndex > 0 ? `第 ${sectionIndex} 节` : "规划位置";
  const paragraph = Number.isFinite(paragraphIndex) && paragraphIndex > 0 ? `第 ${paragraphIndex} 段后` : "合适段落后";
  return `${section} · ${paragraph}`;
}

export function contentPlanComponentPositionLabel(component: unknown): string {
  const rawComponent = asRecord(component);
  const sectionIndex = Number(firstField(rawComponent, "sectionIndex", "section_index") || 0);
  const paragraphIndex = Number(firstField(rawComponent, "paragraphIndex", "paragraph_index") || 0);
  const section = Number.isFinite(sectionIndex) && sectionIndex > 0 ? `第 ${sectionIndex} 节` : "规划位置";
  const paragraph = Number.isFinite(paragraphIndex) && paragraphIndex > 0 ? `第 ${paragraphIndex} 段后` : "合适段落后";
  return `${section} · ${paragraph}`;
}

export function normalizeContentPlanComponentType(value: unknown): string {
  const text = String(value || "")
    .trim()
    .toLowerCase()
    .replace(/-/g, "_");
  if (!text) return "";
  if (
    text === "compare" ||
    text.includes("compare") ||
    text.includes("comparison") ||
    text.includes("table") ||
    text.includes("表")
  )
    return "table";
  if (text.includes("card") || text.includes("list") || text.includes("卡片") || text.includes("要点")) return "cards";
  if (
    text.includes("quote") ||
    text.includes("blockquote") ||
    text.includes("judgment") ||
    text.includes("key_point") ||
    text.includes("判断") ||
    text.includes("引用")
  ) {
    return "key_judgment";
  }
  if (text === "paragraph" || text === "paragraph_block") return "";
  return text;
}

export function contentPlanComponentLabel(value: unknown): string {
  const type = normalizeContentPlanComponentType(value);
  return (CONTENT_PLAN_COMPONENT_LABELS as Record<string, string>)[type] || "结构组件";
}

export function contentPlanElementLabel(value: unknown): string {
  return (CONTENT_PLAN_ELEMENT_LABELS as Record<string, string>)[String(value || "").trim()] || "自然段";
}

export function contentPlanSectionNumber(index: unknown): string {
  return String(Number(index) + 1).padStart(2, "0");
}

export function contentPlanSectionHeading(section: unknown, index: unknown): string {
  const rawSection = asRecord(section);
  return (rawSection?.["heading"] ||
    `第 ${Number(firstField(rawSection, "planSectionIndex", "plan_section_index") || Number(index) + 1)} 节`) as string;
}

export function streamStatusLabel(status: unknown): string {
  if (status === "queued") return "准备中";
  if (status === "running") return "执行中";
  if (status === "completed") return "已完成";
  if (status === "failed") return "失败";
  if (status === "canceled") return "已取消";
  if (status === "draft" || status === "saved") return "草稿";
  if (status === "generating") return "生成中";
  if (status === "ready") return "待确认";
  if (status === "ready_to_publish") return "待发送到草稿箱";
  if (status === "published") return "历史发送（待核对）";
  return (status || "准备中") as string;
}
