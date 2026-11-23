<script setup lang="ts">
import { computed } from "vue";
import { RouterLink } from "vue-router";

import { AppModal } from "@/shared/ui";
import { useWriterWorkbenchHost } from "../engine/runtime/writerWorkbenchHost";

const host = useWriterWorkbenchHost();

interface PreviewImageModalProps {
  open?: boolean | undefined;
  alt?: string | undefined;
  prompt?: string | undefined;
  previewUrl?: string | undefined;
  previewName?: string | undefined;
  imageLoading?: boolean | undefined;
  uploading?: boolean | undefined;
}

const props = withDefaults(defineProps<PreviewImageModalProps>(), {
  open: false,
  alt: "配图",
  prompt: "",
  previewUrl: "",
  previewName: "",
  imageLoading: false,
  uploading: false,
});

const emit = defineEmits<{
  "choose-local": [];
  generate: [];
  insert: [];
  "update:alt": [value: string];
  "update:open": [value: boolean];
  "update:prompt": [value: string];
}>();

const openModel = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});

const altModel = computed({
  get: () => props.alt,
  set: (value) => emit("update:alt", value),
});

const promptModel = computed({
  get: () => props.prompt,
  set: (value) => emit("update:prompt", value),
});

function close() {
  emit("update:open", false);
}
</script>

<template>
  <AppModal v-model:open="openModel" title="插入图片" :confirm-loading="imageLoading || uploading">
    <template #footer>
      <div class="preview-editor-modal-footer">
        <button type="button" class="preview-editor-secondary-btn" @click="close">关闭</button>
        <button
          v-if="previewUrl"
          type="button"
          class="preview-editor-primary-btn"
          :disabled="imageLoading || uploading"
          @click="emit('insert')"
        >
          确定插入 AI 图片
        </button>
      </div>
    </template>
    <div class="preview-editor-image-panel">
      <label>
        <span>图片标题</span>
        <input v-model="altModel" type="text" placeholder="比如：销售费用与研发费用对比" />
      </label>
      <button type="button" class="preview-editor-secondary-btn" :disabled="uploading" @click="emit('choose-local')">
        {{ uploading ? "上传中" : "选择本地图片" }}
      </button>
      <label>
        <span>AI 图片要求</span>
        <textarea
          v-model="promptModel"
          rows="4"
          placeholder="例如：16:9 科技商业风格，表现 AI 算力成本和企业决策压力，不要文字"
        ></textarea>
      </label>
      <button type="button" class="preview-editor-secondary-btn" :disabled="imageLoading" @click="emit('generate')">
        {{ imageLoading ? "生成中" : "生成 AI 图片预览" }}
      </button>
      <p v-if="host">使用你配置的图片模型，生成后可审阅并采用。
        <RouterLink to="/settings?section=models&modelType=image">配置图片模型</RouterLink>
      </p>
      <div v-if="previewUrl" class="image-preview-box">
        <img :src="previewUrl" :alt="previewName || 'AI 配图预览'" />
        <span>预览确认无误后，点击底部按钮插入正文。</span>
      </div>
    </div>
  </AppModal>
</template>

<style scoped src="../styles/PreviewImageModal.css"></style>
