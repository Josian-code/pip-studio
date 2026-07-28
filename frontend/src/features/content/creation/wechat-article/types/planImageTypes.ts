export interface PlanImageRecord {
  [key: string]: unknown;
}

export interface PlanImageLike extends PlanImageRecord {
  alt?: unknown | undefined;
  anchor_id?: unknown | undefined;
  anchorId?: unknown | undefined;
  caption?: unknown | undefined;
  display_width_percent?: unknown | undefined;
  displayWidthPercent?: unknown | undefined;
  figcaption?: unknown | undefined;
  generation_prompt?: unknown | undefined;
  generationPrompt?: unknown | undefined;
  goal?: unknown | undefined;
  heading?: unknown | undefined;
  id?: unknown | undefined;
  image_caption?: unknown | undefined;
  imageCaption?: unknown | undefined;
  image_id?: unknown | undefined;
  image_prompt?: unknown | undefined;
  imageId?: unknown | undefined;
  imagePrompt?: unknown | undefined;
  image_title?: unknown | undefined;
  image_width_percent?: unknown | undefined;
  imageTitle?: unknown | undefined;
  imageWidthPercent?: unknown | undefined;
  insert_after_paragraph_index?: unknown | undefined;
  insert_after_section_index?: unknown | undefined;
  insertAfterParagraphIndex?: unknown | undefined;
  insertAfterSectionIndex?: unknown | undefined;
  paragraph_index?: unknown | undefined;
  paragraphIndex?: unknown | undefined;
  plan_section_id?: unknown | undefined;
  planSectionId?: unknown | undefined;
  prompt?: unknown | undefined;
  role?: unknown | undefined;
  section_anchor?: unknown | undefined;
  section_heading?: unknown | undefined;
  section_id?: unknown | undefined;
  section_index?: unknown | undefined;
  sectionAnchor?: unknown | undefined;
  sectionHeading?: unknown | undefined;
  sectionId?: unknown | undefined;
  sectionIndex?: unknown | undefined;
  title?: unknown | undefined;
  width?: unknown | undefined;
  width_percent?: unknown | undefined;
  widthPercent?: unknown | undefined;
}

export interface PlanImageDraft extends PlanImageLike {
  paragraph_index: number;
  prompt: string;
  section_index: number;
  width_percent: number;
}
