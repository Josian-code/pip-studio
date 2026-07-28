<script setup lang="ts">
import { computed } from "vue";

import { AppModal } from "@/shared/ui";

interface PreviewLinkModalProps {
  href?: string | undefined;
  open?: boolean | undefined;
}

const props = withDefaults(defineProps<PreviewLinkModalProps>(), {
  href: "https://",
  open: false,
});

const emit = defineEmits<{
  submit: [];
  "update:href": [value: string];
  "update:open": [value: boolean];
}>();

const openModel = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});

const hrefModel = computed({
  get: () => props.href,
  set: (value) => emit("update:href", value),
});
</script>

<template>
  <AppModal v-model:open="openModel" title="输入链接地址" ok-text="确认" cancel-text="取消" @ok="emit('submit')">
    <div class="preview-link-form">
      <input
        v-model="hrefModel"
        aria-label="输入链接地址"
        placeholder="https://"
        type="url"
        @keydown.enter.prevent="emit('submit')"
      />
    </div>
  </AppModal>
</template>

<style scoped src="../styles/PreviewLinkModal.css"></style>
