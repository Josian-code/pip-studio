<script setup lang="ts">
import type { CSSProperties, Component } from "vue";
import { Flame, Type, Link, FilePenLine } from "lucide-vue-next";

import { AppWorkspaceLoading } from "@/shared/ui";
import type { StickerCreatorForm, StickerImage, StickerPlan, UploadedStickerImage } from "../types";
import StickerEntryRail from "./StickerEntryRail.vue";
import StickerImagePreviewModal from "./StickerImagePreviewModal.vue";
import StickerPlanColumn from "./StickerPlanColumn.vue";
import StickerPreviewEditorPanel from "./StickerPreviewEditorPanel.vue";
import StickerSourceModePanel from "./StickerSourceModePanel.vue";
import StickerSourceSettingsPanel from "./StickerSourceSettingsPanel.vue";
import StickerSubmitCard from "./StickerSubmitCard.vue";

type StickerSelectOption = {
  label?: string | undefined;
  value?: string | number | undefined;
};

type StickerSourceMode = {
  key: string;
  title: string;
  desc: string;
  icon: Component;
};

type StickerCreatorFormField = keyof StickerCreatorForm;
type StickerCreatorPlanTextField = "caption" | "title";
type StickerCreatorImageTextField = "prompt";

const sourceModes: StickerSourceMode[] = [
  {
    key: "hotspot",
    title: "热点素材",
    desc: "不知道写什么时，从热点里选一条，系统转成公众号贴图。",
    icon: Flame,
  },
  { key: "title", title: "标题主题", desc: "你已经有想法，系统帮你延展成图片顺序和配文。", icon: Type },
  { key: "link", title: "文章链接", desc: "看到一篇不错的文章，贴链接后识别原文再创作。", icon: Link },
  { key: "upload", title: "全新创作", desc: "已有图片和文案，直接进入公众号贴图编辑。", icon: FilePenLine },
];

defineProps<{
  canPublish: boolean;
  captionWordOptions: StickerSelectOption[];
  countOptions: StickerSelectOption[];
  editableTags: string;
  form: StickerCreatorForm;
  generatingAll: boolean;
  hotspotSelectOptions: StickerSelectOption[];
  imagePreviewOpen: boolean;
  imagePreviewTarget: StickerImage | null;
  loading: boolean;
  plan: StickerPlan | null;
  planning: boolean;
  primaryActionLabel: string;
  publishing: boolean;
  selectedImage: StickerImage | null;
  selectedImageId: string;
  selectedStickerSizeHint: string;
  stickerImageAspectStyle: CSSProperties;
  stickerSizePresetOptions: StickerSelectOption[];
  uploadedImages: UploadedStickerImage[];
}>();

const emit = defineEmits<{
  (event: "generate-all-images"): void;
  (event: "generate-image", image: StickerImage): void;
  (event: "handle-hotspot-dropdown-scroll", value: Event): void;
  (event: "handle-primary-action"): void;
  (event: "handle-replacement", value: Event): void;
  (event: "handle-upload-files", value: Event): void;
  (event: "open-article-creator"): void;
  (event: "open-image-preview", image: StickerImage | null): void;
  (event: "pick-source-mode", value: string): void;
  (event: "publish-sticker-post"): void;
  (event: "remove-uploaded-image", imageId: string): void;
  (event: "set-sticker-size-from-ratio", value: unknown): void;
  (event: "sync-custom-sticker-size"): void;
  (event: "update:editableTags", value: string): void;
  (event: "update:imagePreviewOpen", value: boolean): void;
  (event: "update:selectedImageId", value: string): void;
  (event: "update-creator-form-field", field: StickerCreatorFormField, value: unknown): void;
  (event: "update-creator-plan-text-field", field: StickerCreatorPlanTextField, value: unknown): void;
  (event: "update-creator-selected-image-field", field: StickerCreatorImageTextField, value: unknown): void;
}>();

function isCreatorFormField(field: keyof StickerCreatorForm): field is StickerCreatorFormField {
  return field !== "sourceType";
}

function updateCreatorFormField(field: keyof StickerCreatorForm, value: unknown) {
  if (isCreatorFormField(field)) {
    emit("update-creator-form-field", field, value);
  }
}
</script>

<template>
  <div class="sticker-page-vue">
    <AppWorkspaceLoading v-if="loading" />

    <template v-else>
      <div class="sticker-workspace">
        <StickerEntryRail @open-article="emit('open-article-creator')" />

        <main class="sticker-main">
          <StickerSourceModePanel
            :modes="sourceModes"
            :selected-mode="form.sourceType"
            @select="emit('pick-source-mode', $event)"
          />

          <StickerSourceSettingsPanel
            :form="form"
            :hotspot-select-options="hotspotSelectOptions"
            :uploaded-images="uploadedImages"
            :image-aspect-style="stickerImageAspectStyle"
            :size-preset-options="stickerSizePresetOptions"
            :size-hint="selectedStickerSizeHint"
            :count-options="countOptions"
            :caption-word-options="captionWordOptions"
            @hotspot-scroll="emit('handle-hotspot-dropdown-scroll', $event)"
            @size-change="emit('set-sticker-size-from-ratio', $event)"
            @size-blur="emit('sync-custom-sticker-size')"
            @upload-files="emit('handle-upload-files', $event)"
            @remove-upload="emit('remove-uploaded-image', $event)"
            @update-form-field="updateCreatorFormField"
          />

          <slot v-if="form.sourceType !== 'upload'" name="caption-defaults" />
          <StickerSubmitCard :loading="planning" :label="primaryActionLabel" @submit="emit('handle-primary-action')" />

          <div v-if="plan" class="sticker-result-grid" :class="{ 'is-upload-edit': plan.sourceType === 'upload' }">
            <StickerPlanColumn
              :plan="plan"
              :selected-image-id="selectedImage?.id || ''"
              :generating-all="generatingAll"
              @select-image="emit('update:selectedImageId', $event)"
              @generate-image="emit('generate-image', $event)"
              @generate-all="emit('generate-all-images')"
            />

            <StickerPreviewEditorPanel
              :editable-tags="editableTags"
              :plan="plan"
              :selected-image="selectedImage"
              :selected-image-id="selectedImage?.id || ''"
              :can-publish="canPublish"
              :publishing="publishing"
              @update:editable-tags="emit('update:editableTags', $event)"
              @select-image="emit('update:selectedImageId', $event)"
              @preview-image="emit('open-image-preview', $event)"
              @generate-image="emit('generate-image', $event)"
              @replacement-change="emit('handle-replacement', $event)"
              @publish="emit('publish-sticker-post')"
              @update-plan-field="(field, value) => emit('update-creator-plan-text-field', field, value)"
              @update-selected-image-field="(field, value) => emit('update-creator-selected-image-field', field, value)"
            />
          </div>
        </main>
        <StickerImagePreviewModal
          :open="imagePreviewOpen"
          :target="imagePreviewTarget"
          @update:open="emit('update:imagePreviewOpen', $event)"
        />
      </div>
    </template>
  </div>
</template>

<style scoped src="../styles/StickerPostCreatorPageView.css"></style>
