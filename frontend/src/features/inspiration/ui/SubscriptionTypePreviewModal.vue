<script setup lang="ts">
import { AppModal } from "@/shared/ui";
import SubscriptionTypePreview from "./SubscriptionTypePreview.vue";
import type { InspirationContentType } from "../api";

defineOptions({ inheritAttrs: false });
withDefaults(
  defineProps<{
    open: boolean;
    title?: string | undefined;
    description?: string | undefined;
    okText?: string | undefined;
    confirmLoading?: boolean | undefined;
    selectedType: InspirationContentType;
  }>(),
  { title: "订阅分类", description: "", okText: "确认", confirmLoading: false }
);
const emit = defineEmits<{
  confirm: [];
  "update:open": [open: boolean];
  "update:selectedType": [type: InspirationContentType];
}>();
</script>

<template>
  <AppModal
    :open="open"
    :title="title"
    :description="description"
    size="lg"
    body-class="inspiration-subscribe-preview-modal"
    :confirm-loading="confirmLoading"
    :ok-text="okText"
    @ok="emit('confirm')"
    @update:open="emit('update:open', $event)"
  >
    <SubscriptionTypePreview
      v-bind="$attrs"
      :selected-type="selectedType"
      @update:selected-type="emit('update:selectedType', $event)"
    >
      <template #settings><slot name="settings" /></template>
    </SubscriptionTypePreview>
  </AppModal>
</template>
