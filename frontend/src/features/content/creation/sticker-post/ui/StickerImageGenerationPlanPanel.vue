<script setup lang="ts">
import { RefreshCw, FilePenLine } from "lucide-vue-next";

import {
  AppButton,
  AppCard,
  AppEmpty,
  AppForm,
  AppFormItem,
  AppInput,
  AppSelect,
  AppTextarea,
  AppTooltip,
} from "@/shared/ui";
import type { StickerImage, StickerPlan } from "../types";

type SelectOption = {
  label?: string | undefined;
  value?: unknown | undefined;
};

type StickerPlanTextField = "caption" | "textPrompt" | "title";
type StickerImageTextField = "prompt" | "title";
type StickerCopyRegenerationTarget = "caption" | "titleCandidates";

interface StickerImageGenerationPlanPanelProps {
  plan: StickerPlan;
  selectedImage?: StickerImage | null | undefined;
  selectedImageId?: string | undefined;
  titleCandidateOptions?: SelectOption[] | undefined;
  copyRegenerating?: string | undefined;
  imageStatusLabel: (image: StickerImage) => string;
}

withDefaults(defineProps<StickerImageGenerationPlanPanelProps>(), {
  selectedImage: null,
  selectedImageId: "",
  titleCandidateOptions: () => [],
  copyRegenerating: "",
});

const emit = defineEmits<{
  "select-image": [image: StickerImage];
  "generate-image": [image: StickerImage];
  "choose-replacement": [image: StickerImage];
  "regenerate-copy": [target: StickerCopyRegenerationTarget];
  "update-plan-field": [field: StickerPlanTextField, value: unknown];
  "update-selected-image-field": [field: StickerImageTextField, value: unknown];
}>();
</script>

<template>
  <aside class="sticker-image-plan-panel">
    <AppCard class="page-panel" :bordered="false">
      <template #title>生成计划</template>

      <div v-if="plan.images.length" class="sticker-side-image-tabs">
        <button
          v-for="item in plan.images"
          :key="item.id"
          type="button"
          class="sticker-side-image-tab"
          :class="{ active: selectedImageId === item.id }"
          @click="emit('select-image', item)"
        >
          {{ item.order }}
        </button>
      </div>

      <div v-if="selectedImage" class="sticker-current-image-form">
        <AppForm layout="vertical">
          <div class="sticker-image-prompt-panel">
            <div class="sticker-current-image-head">
              <span>{{ imageStatusLabel(selectedImage) }}</span>
              <strong>第 {{ selectedImage.order }} 张</strong>
            </div>
            <AppFormItem label="图片名称">
              <AppInput
                :value="selectedImage.title"
                size="large"
                placeholder="这张图的名称"
                @update:value="emit('update-selected-image-field', 'title', $event)"
              />
            </AppFormItem>
            <AppFormItem label="完整中文生图提示词">
              <AppTextarea
                :value="selectedImage.prompt"
                :rows="10"
                placeholder="给生图模型的完整中文提示词"
                @update:value="emit('update-selected-image-field', 'prompt', $event)"
              />
            </AppFormItem>
            <div class="sticker-card-actions">
              <AppButton :loading="selectedImage.generating" @click="emit('generate-image', selectedImage)">
                <RefreshCw v-if="!selectedImage.generating" />
                {{ selectedImage.url ? "重新生成" : "生成图片" }}
              </AppButton>
              <AppButton @click="emit('choose-replacement', selectedImage)">
                <FilePenLine />
                上传替换
              </AppButton>
            </div>
          </div>

          <div class="sticker-copy-panel">
            <div class="sticker-copy-panel-head">
              <label>内容区</label>
            </div>
            <AppFormItem class="sticker-title-form-item">
              <template #label>
                <div class="sticker-copy-label-row">
                  <span>AI生成爆款标题</span>
                  <AppButton
                    class="sticker-copy-title-button"
                    size="small"
                    :loading="copyRegenerating === 'titleCandidates'"
                    @click="emit('regenerate-copy', 'titleCandidates')"
                  >
                    <RefreshCw v-if="copyRegenerating !== 'titleCandidates'" />
                    重新生成标题
                  </AppButton>
                </div>
              </template>
              <AppSelect
                :value="plan.title"
                size="large"
                :options="titleCandidateOptions"
                placeholder="选择一个标题"
                popup-class-name="sticker-title-select-popup"
                @update:value="emit('update-plan-field', 'title', $event)"
              >
                <template #option="{ label }">
                  <AppTooltip placement="left" :title="label">
                    <span class="sticker-title-option">{{ label }}</span>
                  </AppTooltip>
                </template>
              </AppSelect>
            </AppFormItem>
            <AppFormItem label="文本提示词">
              <AppTextarea
                :value="plan.textPrompt"
                :rows="7"
                placeholder="填写生成公众号贴图配文时要遵循的提示词"
                @update:value="emit('update-plan-field', 'textPrompt', $event)"
              />
            </AppFormItem>
            <AppButton block :loading="copyRegenerating === 'caption'" @click="emit('regenerate-copy', 'caption')">
              <RefreshCw v-if="copyRegenerating !== 'caption'" />
              按提示词生成文本
            </AppButton>
          </div>
        </AppForm>
      </div>
      <AppEmpty v-else class="sticker-inline-empty" description="规划生成后会显示每张图的生成计划" />
    </AppCard>
  </aside>
</template>

<style scoped src="../styles/StickerImageGenerationPlanPanel.css"></style>
