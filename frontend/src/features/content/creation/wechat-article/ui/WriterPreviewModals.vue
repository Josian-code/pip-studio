<script setup lang="ts">
import PreviewAiModal from "./PreviewAiModal.vue";
import PreviewImageModal from "./PreviewImageModal.vue";
import PreviewLargeImageModal from "./PreviewLargeImageModal.vue";
import PreviewLinkModal from "./PreviewLinkModal.vue";
import PreviewTableModal from "./PreviewTableModal.vue";
import PlanImageEditModal from "./PlanImageEditModal.vue";
import type { WriterPreviewModalsProps } from "../types/articleWriterViewTypes";

withDefaults(defineProps<Partial<WriterPreviewModalsProps>>(), {
  previewAiOpen: false,
  previewAiCanHandoff: false,
  previewAiInstruction: "",
  previewAiTitle: "AI 工具",
  previewAiLoading: false,
  previewAiSelectedText: "",
  previewLargeImageOpen: false,
  previewLargeImageTitle: "图片预览",
  previewLargeImageSrc: "",
  previewLargeImageAlt: "正文配图",
  previewLinkOpen: false,
  previewLinkHref: "https://",
  planImageOpen: false,
  planImageMode: "prompt",
  planImageSectionIndex: 1,
  planImageParagraphIndex: 1,
  planImagePrompt: "",
  planImageWidthPercent: 100,
  planImageTarget: null,
  planImageTitle: "",
  planImagePositionLabel: "",
  planImageReplacementFile: null,
  planImageReplacementPreviewUrl: "",
  planImageReplacementName: "",
  planImageRegenerateLoading: false,
  planImageUploadLoading: false,
  previewTableOpen: false,
  previewTableRows: 3,
  previewTableCols: 3,
  previewTableHeaderColor: "",
  previewCustomTableHeaderColor: "",
  previewTableHeaderPresets: () => [],
  previewTableThemeGradient: "",
  previewImageOpen: false,
  previewImageAlt: "配图",
  previewImagePrompt: "",
  previewImagePreviewUrl: "",
  previewImagePreviewName: "",
  previewImageLoading: false,
  previewImageUploading: false,
});

const emit = defineEmits<{
  "choose-local-preview-image": [];
  "choose-plan-image-file": [];
  "generate-preview-ai-image": [];
  "insert-generated-preview-image": [];
  "insert-preview-table": [];
  "run-preview-ai": [destination?: "assistant"];
  "submit-preview-link": [];
  "submit-plan-image-edit": [];
  "switch-plan-image-edit-mode": [mode: string];
  "update:planImageMode": [mode: string];
  "update:planImageOpen": [value: boolean];
  "update:planImageParagraphIndex": [value: number];
  "update:planImagePrompt": [value: string];
  "update:planImageSectionIndex": [value: number];
  "update:planImageWidthPercent": [value: number];
  "update:previewAiInstruction": [value: string];
  "update:previewAiOpen": [value: boolean];
  "update:previewCustomTableHeaderColor": [value: string];
  "update:previewImageAlt": [value: string];
  "update:previewImageOpen": [value: boolean];
  "update:previewImagePrompt": [value: string];
  "update:previewLargeImageOpen": [value: boolean];
  "update:previewLinkHref": [value: string];
  "update:previewLinkOpen": [value: boolean];
  "update:previewTableCols": [value: number];
  "update:previewTableHeaderColor": [value: string];
  "update:previewTableOpen": [value: boolean];
  "update:previewTableRows": [value: number];
}>();
</script>

<template>
  <PreviewAiModal
    :open="previewAiOpen"
    :instruction="previewAiInstruction"
    :can-handoff="previewAiCanHandoff"
    :title="previewAiTitle"
    :loading="previewAiLoading"
    :selected-text="previewAiSelectedText"
    @update:open="emit('update:previewAiOpen', $event)"
    @update:instruction="emit('update:previewAiInstruction', $event)"
    @run="emit('run-preview-ai', $event)"
  />

  <PreviewLargeImageModal
    :open="previewLargeImageOpen"
    :title="previewLargeImageTitle"
    :src="previewLargeImageSrc"
    :alt="previewLargeImageAlt"
    @update:open="emit('update:previewLargeImageOpen', $event)"
  />

  <PreviewLinkModal
    :open="previewLinkOpen"
    :href="previewLinkHref"
    @update:open="emit('update:previewLinkOpen', $event)"
    @update:href="emit('update:previewLinkHref', $event)"
    @submit="emit('submit-preview-link')"
  />

  <PlanImageEditModal
    :open="planImageOpen"
    :mode="planImageMode"
    :section-index="planImageSectionIndex"
    :paragraph-index="planImageParagraphIndex"
    :prompt="planImagePrompt"
    :width-percent="planImageWidthPercent"
    :target="planImageTarget"
    :title="planImageTitle"
    :position-label="planImagePositionLabel"
    :replacement-file="planImageReplacementFile"
    :replacement-preview-url="planImageReplacementPreviewUrl"
    :replacement-name="planImageReplacementName"
    :regenerate-loading="planImageRegenerateLoading"
    :upload-loading="planImageUploadLoading"
    @update:open="emit('update:planImageOpen', $event)"
    @update:mode="emit('update:planImageMode', $event)"
    @update:section-index="emit('update:planImageSectionIndex', $event)"
    @update:paragraph-index="emit('update:planImageParagraphIndex', $event)"
    @update:prompt="emit('update:planImagePrompt', $event)"
    @update:width-percent="emit('update:planImageWidthPercent', $event)"
    @submit="emit('submit-plan-image-edit')"
    @switch-mode="emit('switch-plan-image-edit-mode', $event)"
    @choose-file="emit('choose-plan-image-file')"
  />

  <PreviewTableModal
    :open="previewTableOpen"
    :rows="previewTableRows"
    :cols="previewTableCols"
    :header-color="previewTableHeaderColor"
    :custom-header-color="previewCustomTableHeaderColor"
    :header-presets="previewTableHeaderPresets"
    :theme-gradient="previewTableThemeGradient"
    @update:open="emit('update:previewTableOpen', $event)"
    @update:rows="emit('update:previewTableRows', $event)"
    @update:cols="emit('update:previewTableCols', $event)"
    @update:header-color="emit('update:previewTableHeaderColor', $event)"
    @update:custom-header-color="emit('update:previewCustomTableHeaderColor', $event)"
    @insert="emit('insert-preview-table')"
  />

  <PreviewImageModal
    :open="previewImageOpen"
    :alt="previewImageAlt"
    :prompt="previewImagePrompt"
    :preview-url="previewImagePreviewUrl"
    :preview-name="previewImagePreviewName"
    :image-loading="previewImageLoading"
    :uploading="previewImageUploading"
    @update:open="emit('update:previewImageOpen', $event)"
    @update:alt="emit('update:previewImageAlt', $event)"
    @update:prompt="emit('update:previewImagePrompt', $event)"
    @choose-local="emit('choose-local-preview-image')"
    @generate="emit('generate-preview-ai-image')"
    @insert="emit('insert-generated-preview-image')"
  />
</template>
