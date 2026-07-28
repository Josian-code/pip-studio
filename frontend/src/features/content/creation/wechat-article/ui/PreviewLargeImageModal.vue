<script setup lang="ts">
import { computed } from "vue";

import { AppModal } from "@/shared/ui";

interface PreviewLargeImageModalProps {
  open?: boolean | undefined;
  title?: string | undefined;
  src?: string | undefined;
  alt?: string | undefined;
}

const props = withDefaults(defineProps<PreviewLargeImageModalProps>(), {
  open: false,
  title: "",
  src: "",
  alt: "正文配图",
});

const emit = defineEmits<{
  "update:open": [value: boolean];
}>();

const openModel = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});

const displayTitle = computed(() => props.title || "图片预览");
const displayAlt = computed(() => props.alt || "正文配图");
</script>

<template>
  <AppModal
    v-model:open="openModel"
    :title="displayTitle"
    :footer="null"
    centered
    width="760px"
    class="preview-large-image-modal"
  >
    <div class="preview-large-image-viewer">
      <img :src="src" :alt="displayAlt" />
    </div>
  </AppModal>
</template>

<style scoped src="../styles/PreviewLargeImageModal.css"></style>
