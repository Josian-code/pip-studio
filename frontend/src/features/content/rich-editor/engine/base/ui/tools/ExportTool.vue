<script setup lang="ts">
import { Copy, Download } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";

const emit = defineEmits<{
  "copy-article": [];
  "download-article": [];
}>();
</script>

<template>
  <ToolbarButton label="复制全文" @press="emit('copy-article')">
    <Copy />
  </ToolbarButton>
  <ToolbarButton label="下载 HTML" @press="emit('download-article')">
    <Download />
  </ToolbarButton>
</template>
