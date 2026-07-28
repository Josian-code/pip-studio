<script setup lang="ts">
import type { CSSProperties } from "vue";
import { ref } from "vue";
import { FilePenLine } from "lucide-vue-next";

import { AppCard, AppForm, AppFormItem, AppInput, AppInputNumber, AppSelect, AppTextarea } from "@/shared/ui";
import { CUSTOM_STICKER_RATIO, MAX_STICKER_IMAGE_SIZE, MIN_STICKER_IMAGE_SIZE } from "../config";
import type { StickerCreatorForm, UploadedStickerImage } from "../types";

type SelectOption = {
  label?: string | undefined;
  value?: string | number | undefined;
};

type StickerCreatorFormField = keyof StickerCreatorForm;

interface StickerSourceSettingsPanelProps {
  form: StickerCreatorForm;
  hotspotSelectOptions?: SelectOption[] | undefined;
  uploadedImages?: UploadedStickerImage[] | undefined;
  imageAspectStyle?: CSSProperties | undefined;
  sizePresetOptions?: SelectOption[] | undefined;
  sizeHint?: string | undefined;
  countOptions?: SelectOption[] | undefined;
  captionWordOptions?: SelectOption[] | undefined;
}

withDefaults(defineProps<StickerSourceSettingsPanelProps>(), {
  hotspotSelectOptions: () => [],
  uploadedImages: () => [],
  imageAspectStyle: () => ({}),
  sizePresetOptions: () => [],
  sizeHint: "",
  countOptions: () => [],
  captionWordOptions: () => [],
});

const emit = defineEmits<{
  "hotspot-scroll": [event: Event];
  "size-change": [value: unknown];
  "size-blur": [];
  "upload-files": [event: Event];
  "remove-upload": [imageId: string];
  "update-form-field": [field: StickerCreatorFormField, value: unknown];
}>();
const uploadInput = ref<HTMLInputElement | null>(null);

function chooseUploadFiles() {
  uploadInput.value?.click();
}
</script>

<template>
  <AppCard class="page-panel" :bordered="false" title="素材和设置">
    <AppForm layout="vertical">
      <div v-if="form.sourceType === 'hotspot'" class="form-grid-ant">
        <AppFormItem label="选择热点" class="span-2">
          <AppSelect
            :value="form.hotspotId"
            size="large"
            :options="hotspotSelectOptions"
            show-search
            placeholder="请选择一条热点素材"
            @update:value="emit('update-form-field', 'hotspotId', $event)"
            @popup-scroll="emit('hotspot-scroll', $event)"
          />
          <p class="sticker-field-hint">适合没有明确选题时，直接从已抓取热点开始生成。</p>
        </AppFormItem>
      </div>

      <div v-else-if="form.sourceType === 'title'" class="form-grid-ant">
        <AppFormItem label="你的想法 / 主题" class="span-2">
          <AppInput
            :value="form.imageTitle"
            size="large"
            placeholder="比如：孩子成绩下滑，先别急着补课"
            @update:value="emit('update-form-field', 'imageTitle', $event)"
          />
        </AppFormItem>
        <AppFormItem label="生图要点（可选）" class="span-2">
          <AppTextarea
            :value="form.imagePoints"
            :rows="4"
            placeholder="补充你希望延展的角度、画面、重点或禁忌。"
            @update:value="emit('update-form-field', 'imagePoints', $event)"
          />
        </AppFormItem>
      </div>

      <div v-else-if="form.sourceType === 'link'" class="form-grid-ant">
        <AppFormItem label="文章链接" class="span-2">
          <AppInput
            :value="form.sourceUrl"
            size="large"
            placeholder="粘贴公众号文章或网页链接"
            @update:value="emit('update-form-field', 'sourceUrl', $event)"
          />
          <p class="sticker-field-hint">系统会先识别链接内容，再按公众号贴图形式重新组织图片和配文。</p>
        </AppFormItem>
      </div>

      <div v-else class="sticker-upload-panel">
        <input
          ref="uploadInput"
          class="sticker-hidden-input"
          type="file"
          accept="image/*"
          multiple
          hidden
          style="display: none"
          tabindex="-1"
          @change="emit('upload-files', $event)"
        />
        <div class="sticker-upload-list" :class="{ empty: !uploadedImages.length }">
          <article
            v-for="item in uploadedImages"
            :key="item.id"
            class="sticker-upload-item"
            :style="imageAspectStyle"
            @click="chooseUploadFiles"
          >
            <img :src="item.url" :alt="item.name" />
            <button type="button" aria-label="删除图片" @click.stop="emit('remove-upload', item.id)">×</button>
          </article>
          <button
            type="button"
            class="sticker-upload-slot"
            :style="imageAspectStyle"
            aria-label="上传图片"
            @click="chooseUploadFiles"
          >
            <FilePenLine />
          </button>
        </div>
        <div class="sticker-upload-text-stack">
          <AppFormItem label="标题">
            <AppInput
              :value="form.uploadTitle"
              size="large"
              placeholder="填写公众号贴图标题"
              @update:value="emit('update-form-field', 'uploadTitle', $event)"
            />
          </AppFormItem>
          <AppFormItem label="配文">
            <AppTextarea
              :value="form.uploadText"
              :rows="5"
              placeholder="填写图片下方配文"
              @update:value="emit('update-form-field', 'uploadText', $event)"
            />
          </AppFormItem>
        </div>
      </div>

      <div class="form-grid-ant sticker-size-config-grid">
        <AppFormItem label="图片尺寸">
          <AppSelect
            :value="form.imageRatioPreset"
            size="large"
            :options="sizePresetOptions"
            @update:value="emit('update-form-field', 'imageRatioPreset', $event)"
            @change="emit('size-change', $event)"
          />
          <p class="sticker-field-hint">{{ sizeHint }}</p>
        </AppFormItem>
        <div v-if="form.imageRatioPreset === CUSTOM_STICKER_RATIO" class="sticker-custom-size-row">
          <AppFormItem label="宽度 px">
            <AppInputNumber
              :value="form.imageWidth"
              size="large"
              :min="MIN_STICKER_IMAGE_SIZE"
              :max="MAX_STICKER_IMAGE_SIZE"
              :precision="0"
              @update:value="emit('update-form-field', 'imageWidth', $event)"
              @blur="emit('size-blur')"
            />
          </AppFormItem>
          <AppFormItem label="高度 px">
            <AppInputNumber
              :value="form.imageHeight"
              size="large"
              :min="MIN_STICKER_IMAGE_SIZE"
              :max="MAX_STICKER_IMAGE_SIZE"
              :precision="0"
              @update:value="emit('update-form-field', 'imageHeight', $event)"
              @blur="emit('size-blur')"
            />
          </AppFormItem>
        </div>
      </div>

      <div v-if="form.sourceType !== 'upload'" class="form-grid-ant sticker-config-grid">
        <AppFormItem label="图片数量">
          <AppSelect
            :value="form.imageCount"
            size="large"
            :options="countOptions"
            :disabled="form.sourceType === 'upload'"
            @update:value="emit('update-form-field', 'imageCount', $event)"
          />
        </AppFormItem>
        <AppFormItem label="配文字数">
          <AppSelect
            :value="form.captionWords"
            size="large"
            :options="captionWordOptions"
            @update:value="emit('update-form-field', 'captionWords', $event)"
          />
        </AppFormItem>
        <AppFormItem label="关键点 / 注意点" class="span-2">
          <AppTextarea
            :value="form.keyPoints"
            :rows="3"
            placeholder="这次一定要表达的点、不能出现的内容、口吻要求。"
            @update:value="emit('update-form-field', 'keyPoints', $event)"
          />
        </AppFormItem>
      </div>
    </AppForm>
  </AppCard>
</template>

<style scoped src="../styles/StickerSourceSettingsPanel.css"></style>
