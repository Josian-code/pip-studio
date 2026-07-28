<script setup lang="ts">
import { inject } from "vue";
import { appMessage as message } from "@/shared/lib/notification";

import StickerPostEditorPageView from "./StickerPostEditorPageView.vue";
import { useStickerPostEditorRuntime } from "../model/runtime/useStickerPostEditorRuntime";

const refreshShellSession = inject("refreshShellSession", async () => {});
const shellSession = inject("shellSession", null);

const {
  canPublish,
  captionStreaming,
  chooseReplacementFor,
  continueImageGeneration,
  copyRegenerating,
  editableTags,
  generateImage,
  generatingAll,
  generationInfoItems,
  goToStickerCreator,
  handleCaptionBlur,
  handleReplacement,
  imageGenerationContinueVisible,
  imagePreviewOpen,
  imagePreviewTarget,
  imageStatusLabel,
  loading,
  missingDraft,
  normalizeEditableTags,
  openImagePreview,
  plan,
  planning,
  publishStickerPost,
  publishing,
  regenerateCopy,
  replaceInput,
  saveDraft,
  selectImage,
  stopImageGeneration,
  selectedImage,
  selectedImageIndex,
  titleCandidateOptions,
  updatePlanTextField,
  updateSelectedImageTextField,
} = useStickerPostEditorRuntime({
  refreshShellSession,
  shellSession,
  notify: message,
});
</script>

<template>
  <StickerPostEditorPageView
    v-model:editable-tags="editableTags"
    v-model:image-preview-open="imagePreviewOpen"
    :can-publish="canPublish"
    :caption-streaming="captionStreaming"
    :copy-regenerating="copyRegenerating"
    :generating-all="generatingAll"
    :generation-info-items="generationInfoItems"
    :image-generation-continue-visible="imageGenerationContinueVisible"
    :image-preview-target="imagePreviewTarget"
    :image-status-label="imageStatusLabel"
    :loading="loading"
    :missing-draft="missingDraft"
    :plan="plan"
    :planning="planning"
    :publishing="publishing"
    :selected-image="selectedImage"
    :selected-image-index="selectedImageIndex"
    :title-candidate-options="titleCandidateOptions"
    @caption-blur="handleCaptionBlur"
    @choose-replacement-for="chooseReplacementFor"
    @continue-image-generation="continueImageGeneration"
    @generate-image="generateImage"
    @go-to-sticker-creator="goToStickerCreator"
    @handle-replacement="handleReplacement"
    @normalize-editable-tags="normalizeEditableTags"
    @open-image-preview="openImagePreview"
    @publish-sticker-post="publishStickerPost"
    @regenerate-copy="regenerateCopy"
    @save-draft="saveDraft"
    @select-image="selectImage"
    @set-replace-input="replaceInput = $event"
    @stop-image-generation="stopImageGeneration"
    @update-plan-text-field="updatePlanTextField"
    @update-selected-image-text-field="updateSelectedImageTextField"
  />
</template>
