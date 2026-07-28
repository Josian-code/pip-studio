<script setup lang="ts">
import { inject } from "vue";
import { appMessage as message } from "@/shared/lib/notification";

import StickerPostCreatorPageView from "./StickerPostCreatorPageView.vue";
import { useStickerPostCreatorRuntime } from "../model/runtime/useStickerPostCreatorRuntime";
import type { StickerCreatorForm } from "../types";

const refreshShellSession = inject("refreshShellSession", async () => {});
const shellSession = inject("shellSession", null);

const {
  canPublish,
  captionWordOptions,
  countOptions,
  editableTags,
  form,
  generateAllImages,
  generateImage,
  generatingAll,
  handleHotspotDropdownScroll,
  handlePrimaryAction,
  handleReplacement,
  handleUploadFiles,
  hotspotSelectOptions,
  imagePreviewOpen,
  imagePreviewTarget,
  loading,
  openArticleCreator,
  openImagePreview,
  pickSourceMode,
  plan,
  planning,
  primaryActionLabel,
  publishStickerPost,
  publishing,
  removeUploadedImage,
  selectedImage,
  selectedImageId,
  selectedStickerSizeHint,
  setStickerSizeFromRatio,
  stickerImageAspectStyle,
  stickerSizePresetOptions,
  syncCustomStickerSize,
  updateCreatorFormField,
  updateCreatorPlanTextField,
  updateCreatorSelectedImageField,
  uploadedImages,
} = useStickerPostCreatorRuntime({
  refreshShellSession,
  shellSession,
  notify: message,
});

function isCreatorRuntimeField(field: keyof StickerCreatorForm): field is Parameters<typeof updateCreatorFormField>[0] {
  return field !== "sourceType";
}

function updateCreatorFormRuntimeField(field: keyof StickerCreatorForm, value: unknown) {
  if (isCreatorRuntimeField(field)) {
    updateCreatorFormField(field, value);
  }
}

function handleHotspotScroll(value: unknown) {
  if (value instanceof Event) {
    handleHotspotDropdownScroll(value);
  }
}
</script>

<template>
  <StickerPostCreatorPageView
    v-model:editable-tags="editableTags"
    v-model:image-preview-open="imagePreviewOpen"
    v-model:selected-image-id="selectedImageId"
    :can-publish="canPublish"
    :caption-word-options="captionWordOptions"
    :count-options="countOptions"
    :form="form"
    :generating-all="generatingAll"
    :hotspot-select-options="hotspotSelectOptions"
    :image-preview-target="imagePreviewTarget"
    :loading="loading"
    :plan="plan"
    :planning="planning"
    :primary-action-label="primaryActionLabel"
    :publishing="publishing"
    :selected-image="selectedImage"
    :selected-sticker-size-hint="selectedStickerSizeHint"
    :sticker-image-aspect-style="stickerImageAspectStyle"
    :sticker-size-preset-options="stickerSizePresetOptions"
    :uploaded-images="uploadedImages"
    @generate-all-images="generateAllImages"
    @generate-image="generateImage"
    @handle-hotspot-dropdown-scroll="handleHotspotScroll"
    @handle-primary-action="handlePrimaryAction"
    @handle-replacement="handleReplacement"
    @handle-upload-files="handleUploadFiles"
    @open-article-creator="openArticleCreator"
    @open-image-preview="openImagePreview"
    @pick-source-mode="pickSourceMode"
    @publish-sticker-post="publishStickerPost"
    @remove-uploaded-image="removeUploadedImage"
    @set-sticker-size-from-ratio="setStickerSizeFromRatio"
    @sync-custom-sticker-size="syncCustomStickerSize"
    @update-creator-form-field="updateCreatorFormRuntimeField"
    @update-creator-plan-text-field="updateCreatorPlanTextField"
    @update-creator-selected-image-field="updateCreatorSelectedImageField"
  />
</template>
