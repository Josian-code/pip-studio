import { findInlineImageSourceNode } from "./previewImageSourceEditing";
import { imageWidthPercentFromSourceNode, planImageWidthPercent } from "./previewImages";
import { clampPreviewImageWidthPercent } from "./previewImageSizing";
import type { PlanImageDraft, PlanImageLike } from "../types/planImageTypes";

type PlanImageDraftValues = {
  paragraphIndex?: unknown | undefined;
  prompt?: unknown | undefined;
  sectionIndex?: unknown | undefined;
  widthPercent?: unknown | undefined;
};

type PlanImagePatch = {
  paragraph_index: number;
  prompt: string;
  section_index: number;
  width_percent: number;
};

type VisualPlanLike = {
  images?: unknown[] | undefined;
};

type ContentPlanLike = {
  editorBrief?: {
    visualContract?: {
      visualPlan?: VisualPlanLike | undefined;
    };
    visualPlan?: VisualPlanLike | undefined;
  };
  editor_brief?: {
    visual_contract?: {
      visual_plan?: VisualPlanLike | undefined;
    };
    visual_plan?: VisualPlanLike | undefined;
  };
  visualPlan?: VisualPlanLike | undefined;
  visual_plan?: VisualPlanLike | undefined;
};

function isPlanImageLike(value: unknown): value is PlanImageLike {
  return Boolean(value && typeof value === "object");
}

export function buildPlanImageDraft(image: PlanImageLike = {}, values: PlanImageDraftValues = {}): PlanImageDraft {
  const imageId = String(image.imageId || image.image_id || image.id || "").trim();
  const widthPercent = clampPreviewImageWidthPercent(values.widthPercent || planImageWidthPercent(image));
  return {
    ...image,
    imageId,
    image_id: imageId,
    prompt: String(values.prompt || "").trim(),
    section_index: Math.max(1, Number(values.sectionIndex) || 1),
    paragraph_index: Math.max(1, Number(values.paragraphIndex) || 1),
    widthPercent,
    width_percent: widthPercent,
  };
}

export function patchVisualPlanImage(
  rawVisualPlan: VisualPlanLike | null | undefined,
  imageId: string,
  patch: PlanImagePatch
): void {
  if (!rawVisualPlan || typeof rawVisualPlan !== "object" || !Array.isArray(rawVisualPlan.images)) return;
  const target = rawVisualPlan.images.find((item): item is PlanImageLike => {
    return isPlanImageLike(item) && String(item.imageId || item.image_id || item.id || "").trim() === imageId;
  });
  if (!target) return;
  const previousSectionIndex = Number(
    target.insertAfterSectionIndex ||
      target.insert_after_section_index ||
      target.sectionIndex ||
      target.section_index ||
      target["after_section_index"] ||
      0
  );
  target.prompt = patch.prompt;
  target.width_percent = patch.width_percent;
  target.display_width_percent = patch.width_percent;
  target.insert_after_section_index = patch.section_index;
  target.insert_after_paragraph_index = patch.paragraph_index;
  if (previousSectionIndex && previousSectionIndex !== patch.section_index) {
    delete target.plan_section_id;
    delete target.section_id;
    delete target.anchor_id;
    delete target.section_heading;
    delete target.section_anchor;
  }
}

export function updateContentPlanImageMetadata(
  contentPlan: ContentPlanLike | null | undefined,
  imageId: unknown,
  patch: PlanImagePatch
): void {
  const targetId = String(imageId || "").trim();
  if (!targetId || !contentPlan || typeof contentPlan !== "object") return;
  patchVisualPlanImage(contentPlan.visualPlan, targetId, patch);
  patchVisualPlanImage(contentPlan.visual_plan, targetId, patch);
  patchVisualPlanImage(contentPlan.editorBrief?.visualPlan, targetId, patch);
  patchVisualPlanImage(contentPlan.editorBrief?.visualContract?.visualPlan, targetId, patch);
  patchVisualPlanImage(contentPlan.editor_brief?.visual_plan, targetId, patch);
  patchVisualPlanImage(contentPlan.editor_brief?.visual_contract?.visual_plan, targetId, patch);
}

export function currentPlanImageWidthPercentFromHtml(
  markdown: unknown,
  image: PlanImageLike | null | undefined
): number {
  const imageId = String(image?.imageId || image?.image_id || image?.id || "").trim();
  if (!imageId || typeof document === "undefined") return planImageWidthPercent(image);
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(markdown || "");
  const target = findInlineImageSourceNode(wrapper, imageId);
  if (target) {
    return imageWidthPercentFromSourceNode(target, planImageWidthPercent(image));
  }
  return planImageWidthPercent(image);
}
