<script setup lang="ts">
import { computed } from "vue";
import { RouterLink } from "vue-router";
import { FilePenLine } from "lucide-vue-next";

import { AppModal } from "@/shared/ui";
import { useWriterWorkbenchHost } from "../engine/runtime/writerWorkbenchHost";

const host = useWriterWorkbenchHost();

import type { ContentPlanImageItem, UploadListItem } from "../types/articleWriterViewTypes";
import { clampPreviewImageWidthPercent } from "../lib/previewImageSizing";

interface PlanImageEditModalProps {
  open?: boolean | undefined;
  target?: ContentPlanImageItem | null | undefined;
  title?: string | undefined;
  positionLabel?: string | undefined;
  mode?: string | undefined;
  sectionIndex?: number | undefined;
  paragraphIndex?: number | undefined;
  prompt?: string | undefined;
  widthPercent?: number | undefined;
  replacementFile?: File | UploadListItem | null | undefined;
  replacementPreviewUrl?: string | undefined;
  replacementName?: string | undefined;
  regenerateLoading?: boolean | undefined;
  uploadLoading?: boolean | undefined;
}

const props = withDefaults(defineProps<PlanImageEditModalProps>(), {
  open: false,
  target: null,
  title: "",
  positionLabel: "",
  mode: "prompt",
  sectionIndex: 1,
  paragraphIndex: 1,
  prompt: "",
  widthPercent: 100,
  replacementFile: null,
  replacementPreviewUrl: "",
  replacementName: "",
  regenerateLoading: false,
  uploadLoading: false,
});

const emit = defineEmits<{
  "choose-file": [];
  submit: [];
  "switch-mode": [mode: string, event: MouseEvent];
  "update:mode": [mode: string];
  "update:open": [value: boolean];
  "update:paragraphIndex": [value: number];
  "update:prompt": [value: string];
  "update:sectionIndex": [value: number];
  "update:widthPercent": [value: number];
}>();

const openModel = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});

const sectionIndexModel = computed({
  get: () => props.sectionIndex,
  set: (value) => emit("update:sectionIndex", Number(value)),
});

const paragraphIndexModel = computed({
  get: () => props.paragraphIndex,
  set: (value) => emit("update:paragraphIndex", Number(value)),
});

const promptModel = computed({
  get: () => props.prompt,
  set: (value) => emit("update:prompt", value),
});

const widthPercentModel = computed({
  get: () => props.widthPercent,
  set: (value) => emit("update:widthPercent", clampPreviewImageWidthPercent(value)),
});

const okText = computed(() => {
  if (props.mode === "size") return "确认";
  if (props.mode === "upload") return "上传替换";
  return "重新生成";
});

const confirmLoading = computed(() => {
  if (props.mode === "upload") return props.uploadLoading;
  if (props.mode === "prompt") return props.regenerateLoading;
  return false;
});

const okButtonProps = computed(() => ({
  disabled:
    props.mode === "upload"
      ? !props.replacementFile || props.regenerateLoading
      : props.mode === "prompt"
        ? props.uploadLoading
        : false,
}));

const displayWidthPercent = computed(() => clampPreviewImageWidthPercent(props.widthPercent));

function switchMode(mode: string, event: MouseEvent) {
  emit("update:mode", mode);
  emit("switch-mode", mode, event);
}
</script>

<template>
  <AppModal
    v-model:open="openModel"
    title="编辑正文插图"
    centered
    :ok-text="okText"
    cancel-text="取消"
    :confirm-loading="confirmLoading"
    :ok-button-props="okButtonProps"
    @ok="emit('submit')"
  >
    <div v-if="target" class="plan-image-regenerate-dialog">
      <div class="plan-image-regenerate-summary">
        <strong>{{ title }}</strong>
        <span>{{ positionLabel }}</span>
      </div>
      <label>
        <span>插入位置</span>
        <div class="plan-image-position-fields">
          <input v-model.number="sectionIndexModel" type="number" min="1" />
          <em>节</em>
          <input v-model.number="paragraphIndexModel" type="number" min="1" />
          <em>段后</em>
        </div>
      </label>
      <div class="plan-image-mode-switch" role="tablist" aria-label="插图替换方式">
        <button
          type="button"
          :class="{ active: mode === 'prompt' }"
          @mousedown.prevent
          @click="switchMode('prompt', $event)"
        >
          提示词生成
        </button>
        <button
          type="button"
          :class="{ active: mode === 'upload' }"
          @mousedown.prevent
          @click="switchMode('upload', $event)"
        >
          替换图片
        </button>
        <button
          type="button"
          :class="{ active: mode === 'size' }"
          @mousedown.prevent
          @click="switchMode('size', $event)"
        >
          调整大小
        </button>
      </div>
      <p v-if="mode === 'prompt' && host">使用你配置的图片模型，生成后可审阅并采用。
        <RouterLink to="/settings?section=models&modelType=image">配置图片模型</RouterLink>
      </p>
      <label v-if="mode === 'prompt'">
        <span>图片提示词</span>
        <textarea
          v-model="promptModel"
          rows="6"
          placeholder="写清这张图要表现的对象、事实关系、画面结构和风格。"
        ></textarea>
      </label>
      <div v-else-if="mode === 'upload'" class="plan-image-upload-panel">
        <button
          type="button"
          class="preview-editor-secondary-btn"
          :disabled="regenerateLoading || uploadLoading"
          @click="emit('choose-file')"
        >
          <FilePenLine />
          选择图片
        </button>
        <div v-if="replacementPreviewUrl" class="plan-image-upload-preview">
          <img :src="replacementPreviewUrl" :alt="replacementName || '替换图片预览'" />
          <span>{{ replacementName || "已选择图片" }}</span>
        </div>
        <p v-else>选择图片后，点击“上传替换”会按上方位置替换正文里的这张图。</p>
      </div>
      <div v-else-if="mode === 'size'" class="plan-image-size-panel">
        <div class="plan-image-size-head">
          <span>展示宽度</span>
          <strong>{{ displayWidthPercent }}%</strong>
        </div>
        <div class="plan-image-size-control">
          <button type="button" @click="widthPercentModel = 50">50%</button>
          <input
            v-model.number="widthPercentModel"
            type="range"
            min="20"
            max="100"
            step="5"
            aria-label="图片展示宽度"
          />
          <button type="button" @click="widthPercentModel = 100">100%</button>
        </div>
        <p>确认后会调整正文里这张图的展示大小，不会重新生成图片。</p>
      </div>
    </div>
  </AppModal>
</template>

<style scoped src="../styles/PlanImageEditModal.css"></style>
