<script setup lang="ts">
import { displayMetadata } from "../../lib/social-post";
import { computed } from "vue";
import { ExternalLink, Sparkles } from "lucide-vue-next";

import { AppButton, AppDrawer } from "@/shared/ui";
import { appMessage as message } from "@/shared/lib/notification";
import type { InspirationSubscriptionDetail } from "../../api";
import InspirationContentDetailBody from "./InspirationContentDetailBody.vue";

const props = withDefaults(defineProps<{
  detail: InspirationSubscriptionDetail | null;
  error?: string | undefined;
  loading?: boolean | undefined;
  open: boolean;
  creating?: boolean | undefined;
  showCreate?: boolean | undefined;
  createText?: string | undefined;
}>(), {
  error: "",
  loading: false,
  creating: false,
  showCreate: true,
  createText: "去创作",
});

const emit = defineEmits<{
  "update:open": [open: boolean];
  create: [];
}>();

const drawerOpen = computed({
  get: () => props.open,
  set: (open: boolean) => emit("update:open", open),
});
const originalUrl = computed(() => String(
  props.detail?.canonicalUrl || props.detail?.sourceUrl || ""
).trim());
const language = computed(() => {
  const value = displayMetadata(props.detail?.contentLanguage);
  return /^und$/i.test(value) ? "" : value;
});

function openOriginal() {
  if (!originalUrl.value) {
    message.info("这条内容暂时没有原文链接");
    return;
  }
  window.open(originalUrl.value, "_blank", "noopener,noreferrer");
}
</script>

<template>
  <AppDrawer
    v-model:open="drawerOpen"
    placement="right"
    title="内容详情"
    width="min(960px, 100vw)"
    class="inspiration-content-detail-drawer"
  >
    <InspirationContentDetailBody :detail="detail" :loading="loading" :error="error">
      <template #before-content><slot name="before-content" /></template>
      <template #after-heading><slot name="after-heading" /></template>
      <template v-if="$slots['empty']" #empty><slot name="empty" /></template>
    </InspirationContentDetailBody>

    <template v-if="detail" #footer>
      <div class="inspiration-reader-actions">
        <span v-if="language">{{ language }}</span>
        <div class="inspiration-reader-commands ms-auto">
          <AppButton :disabled="!originalUrl" @click="openOriginal">
            <ExternalLink aria-hidden="true" />
            {{ detail.inspirationType === 'social' ? '查看原帖' : '查看原文' }}
          </AppButton>
          <AppButton v-if="showCreate" type="primary" :disabled="creating" @click="emit('create')">
            <Sparkles aria-hidden="true" />
            {{ createText }}
          </AppButton>
        </div>
      </div>
    </template>
  </AppDrawer>
</template>
