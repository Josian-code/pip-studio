<script setup lang="ts">
import type { ComponentPublicInstance } from "vue";

import { AppButton, AppEmpty, AppWorkspaceLoading } from "@/shared/ui";
import type { StickerImage, StickerPlan } from "../types";
import StickerEditorPlanPanel from "./StickerEditorPlanPanel.vue";
import StickerEditorSubmitCard from "./StickerEditorSubmitCard.vue";
import StickerGenerationInfoCard from "./StickerGenerationInfoCard.vue";
import StickerImageGenerationPlanPanel from "./StickerImageGenerationPlanPanel.vue";
import StickerImagePreviewModal from "./StickerImagePreviewModal.vue";
import StickerPhonePreviewPanel from "./StickerPhonePreviewPanel.vue";

type SelectOption = {
  label?: string | undefined;
  value?: unknown | undefined;
};

type GenerationInfoItem = {
  label: string;
  value: string;
};

type StickerCopyRegenerationTarget = "caption" | "titleCandidates";
type StickerPlanTextField = "caption" | "textPrompt" | "title";
type StickerSelectedImageTextField = "prompt" | "title";

defineProps<{
  canPublish: boolean;
  captionStreaming: boolean;
  copyRegenerating: string;
  editableTags: string;
  generatingAll: boolean;
  generationInfoItems: GenerationInfoItem[];
  imageGenerationContinueVisible: boolean;
  imagePreviewOpen: boolean;
  imagePreviewTarget: StickerImage | null;
  imageStatusLabel: (image: StickerImage) => string;
  loading: boolean;
  missingDraft: boolean;
  plan: StickerPlan | null;
  planning: boolean;
  publishing: boolean;
  selectedImage: StickerImage | null;
  selectedImageIndex: number;
  titleCandidateOptions: SelectOption[];
}>();

const emit = defineEmits<{
  (event: "caption-blur"): void;
  (event: "choose-replacement-for", image: StickerImage): void;
  (event: "continue-image-generation"): void;
  (event: "generate-image", image: StickerImage): void;
  (event: "go-to-sticker-creator"): void;
  (event: "handle-replacement", value: Event): void;
  (event: "normalize-editable-tags"): void;
  (event: "open-image-preview", image: StickerImage | null): void;
  (event: "publish-sticker-post"): void;
  (event: "regenerate-copy", target: StickerCopyRegenerationTarget): void;
  (event: "save-draft"): void;
  (event: "select-image", image: StickerImage): void;
  (event: "set-replace-input", value: HTMLInputElement | null): void;
  (event: "stop-image-generation"): void;
  (event: "update:editableTags", value: string): void;
  (event: "update:imagePreviewOpen", value: boolean): void;
  (event: "update-plan-text-field", field: StickerPlanTextField, value: unknown): void;
  (event: "update-selected-image-text-field", field: StickerSelectedImageTextField, value: unknown): void;
}>();

function setReplaceInputRef(element: Element | ComponentPublicInstance | null) {
  emit("set-replace-input", element instanceof HTMLInputElement ? element : null);
}
</script>

<template>
  <div class="sticker-editor-page">
    <AppWorkspaceLoading v-if="loading" />

    <AppEmpty v-else-if="missingDraft" description="没有找到这条公众号贴图草稿">
      <AppButton type="primary" @click="emit('go-to-sticker-creator')">重新创作</AppButton>
    </AppEmpty>

    <template v-else-if="plan">
      <StickerGenerationInfoCard :items="generationInfoItems" />

      <div class="sticker-editor-layout">
        <StickerEditorPlanPanel
          :plan="plan"
          :planning="planning"
          :selected-image-id="selectedImage?.id || ''"
          @select-image="emit('select-image', $event)"
        />

        <StickerPhonePreviewPanel
          :editable-tags="editableTags"
          :plan="plan"
          :selected-image="selectedImage"
          :selected-image-index="selectedImageIndex"
          :caption-streaming="captionStreaming"
          :planning="planning"
          :generating-all="generatingAll"
          :generation-continue-visible="imageGenerationContinueVisible"
          @update:editable-tags="emit('update:editableTags', $event)"
          @select-image="emit('select-image', $event)"
          @preview-image="emit('open-image-preview', $event)"
          @caption-blur="emit('caption-blur')"
          @normalize-tags="emit('normalize-editable-tags')"
          @save-draft="emit('save-draft')"
          @stop-generation="emit('stop-image-generation')"
          @continue-generation="emit('continue-image-generation')"
          @update-plan-field="(field, value) => emit('update-plan-text-field', field, value)"
        />

        <StickerImageGenerationPlanPanel
          :plan="plan"
          :selected-image="selectedImage"
          :selected-image-id="selectedImage?.id || ''"
          :title-candidate-options="titleCandidateOptions"
          :copy-regenerating="copyRegenerating"
          :image-status-label="imageStatusLabel"
          @select-image="emit('select-image', $event)"
          @generate-image="emit('generate-image', $event)"
          @choose-replacement="emit('choose-replacement-for', $event)"
          @regenerate-copy="emit('regenerate-copy', $event)"
          @update-plan-field="(field, value) => emit('update-plan-text-field', field, value)"
          @update-selected-image-field="(field, value) => emit('update-selected-image-text-field', field, value)"
        />
      </div>

      <StickerEditorSubmitCard
        :disabled="!canPublish || planning"
        :loading="publishing"
        @submit="emit('publish-sticker-post')"
      />

      <input
        :ref="setReplaceInputRef"
        class="sticker-hidden-input"
        type="file"
        accept="image/*"
        hidden
        style="display: none"
        tabindex="-1"
        @change="emit('handle-replacement', $event)"
      />
      <StickerImagePreviewModal
        :open="imagePreviewOpen"
        :target="imagePreviewTarget"
        @update:open="emit('update:imagePreviewOpen', $event)"
      />
    </template>
  </div>
</template>

<style scoped src="../styles/StickerPostEditorPageView.css"></style>
