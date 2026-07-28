<script setup lang="ts">
import { computed, ref } from "vue";
import { Image, RefreshCw, Send, FilePenLine } from "lucide-vue-next";

import { AppButton, AppCard, AppForm, AppFormItem, AppInput, AppPhonePreview, AppTextarea } from "@/shared/ui";
import type { StickerImage, StickerPlan } from "../types";

type StickerPreviewPlanField = "caption" | "title";
type StickerPreviewImageField = "prompt";

interface StickerPreviewEditorPanelProps {
  plan: StickerPlan;
  selectedImage?: StickerImage | null | undefined;
  selectedImageId?: string | undefined;
  editableTags?: string | undefined;
  canPublish?: boolean | undefined;
  publishing?: boolean | undefined;
}

const props = withDefaults(defineProps<StickerPreviewEditorPanelProps>(), {
  selectedImage: null,
  selectedImageId: "",
  editableTags: "",
  canPublish: false,
  publishing: false,
});

const emit = defineEmits<{
  "select-image": [imageId: string];
  "preview-image": [image: StickerImage | null];
  "generate-image": [image: StickerImage];
  "replacement-change": [event: Event];
  publish: [];
  "update:editableTags": [value: string];
  "update-plan-field": [field: StickerPreviewPlanField, value: unknown];
  "update-selected-image-field": [field: StickerPreviewImageField, value: unknown];
}>();

const replaceInput = ref<HTMLInputElement | null>(null);
const editableTagsValue = computed({
  get: () => props.editableTags,
  set: (value) => emit("update:editableTags", value),
});

function chooseReplacement() {
  if (!props.selectedImage) return;
  replaceInput.value?.click();
}
</script>

<template>
  <section class="sticker-preview-column">
    <AppCard class="page-panel" :bordered="false" title="预览和编辑">
      <div class="sticker-preview-phone-shell">
        <AppPhonePreview body-class="sticker-preview-phone-body">
          <div class="sticker-carousel-strip">
            <button
              v-for="item in plan.images"
              :key="item.id"
              type="button"
              class="sticker-thumb"
              :class="{ active: selectedImageId === item.id }"
              @click="emit('select-image', item.id)"
            >
              <img v-if="item.url" :src="item.url" :alt="item.title" />
              <span v-else>{{ item.order }}</span>
            </button>
          </div>

          <div class="sticker-preview-frame" @click="emit('preview-image', selectedImage)">
            <img v-if="selectedImage?.url" :src="selectedImage.url" :alt="selectedImage.title" />
            <div v-else class="sticker-preview-empty">
              <Image />
              <span>选择一张图生成或上传替换</span>
            </div>
          </div>

          <div class="sticker-preview-phone-copy">
            <strong>{{ plan.title || "公众号贴图标题" }}</strong>
            <p>{{ plan.caption || "填写图片下方配文" }}</p>
            <span>{{ editableTagsValue || "#标签 #话题" }}</span>
          </div>
        </AppPhonePreview>
      </div>

      <div v-if="selectedImage" class="sticker-image-editor">
        <div class="form-grid-ant compact-form-grid">
          <AppFormItem label="图片操作">
            <div class="sticker-action-row">
              <AppButton
                v-if="plan.sourceType !== 'upload'"
                :loading="selectedImage.generating"
                @click="emit('generate-image', selectedImage)"
              >
                <RefreshCw />
                重新生成
              </AppButton>
              <AppButton @click="chooseReplacement">
                <FilePenLine />
                上传替换
              </AppButton>
              <input
                ref="replaceInput"
                class="sticker-hidden-input"
                type="file"
                accept="image/*"
                hidden
                style="display: none"
                tabindex="-1"
                @change="emit('replacement-change', $event)"
              />
            </div>
          </AppFormItem>
          <AppFormItem v-if="plan.sourceType !== 'upload'" label="图片提示词" class="span-2">
            <AppTextarea
              :value="selectedImage.prompt"
              :rows="5"
              @update:value="emit('update-selected-image-field', 'prompt', $event)"
            />
          </AppFormItem>
        </div>
      </div>

      <div class="sticker-text-editor">
        <AppForm layout="vertical">
          <AppFormItem label="公众号贴图标题">
            <AppInput
              :value="plan.title"
              size="large"
              maxlength="32"
              show-count
              @update:value="emit('update-plan-field', 'title', $event)"
            />
          </AppFormItem>
          <AppFormItem label="配文">
            <AppTextarea :value="plan.caption" :rows="7" @update:value="emit('update-plan-field', 'caption', $event)" />
          </AppFormItem>
          <AppFormItem label="关联标签">
            <AppInput v-model:value="editableTagsValue" size="large" placeholder="#学习方法 #家庭教育" />
          </AppFormItem>
        </AppForm>
        <div class="sticker-publish-row">
          <span v-if="!canPublish">图片全部生成或上传后才能发布。</span>
          <span v-else>将发送到当前公众号的微信草稿箱。</span>
          <AppButton type="primary" size="large" :disabled="!canPublish" :loading="publishing" @click="emit('publish')">
            <Send />
            发布到草稿箱
          </AppButton>
        </div>
      </div>
    </AppCard>
  </section>
</template>

<style scoped src="../styles/StickerPreviewEditorPanel.css"></style>
