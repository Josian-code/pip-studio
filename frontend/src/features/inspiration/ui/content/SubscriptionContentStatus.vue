<script setup lang="ts">
import { computed } from "vue";
import { RefreshCw } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";
import type { InspirationContentStatus } from "../../api";

const props = defineProps<{
  error?: string | undefined;
  loading?: boolean | undefined;
  status: InspirationContentStatus;
}>();

const emit = defineEmits<{ retry: [] }>();

const statusText = computed(() => ({
  blocked: "来源限制了正文读取，当前展示已有摘要和媒体。",
  expired: "这条内容已超过最近 7 天保留窗口。",
  failed: "原文补齐失败，当前展示已有摘要和媒体。",
  fetching: "正在补齐原文，已有内容可以继续阅读。",
  partial: "当前来源只提供了部分正文，可以按需补齐原文。",
  ready: "",
}[props.status] || ""));
</script>

<template>
  <div
    v-if="status !== 'ready' || error"
    class="inspiration-content-status"
    :class="`is-${status}`"
  >
    <span>{{ error || statusText }}</span>
    <AppButton
      v-if="['partial', 'failed'].includes(status)"
      type="text"
      size="small"
      :loading="loading"
      @click="emit('retry')"
    >
      <RefreshCw aria-hidden="true" />
      补齐原文
    </AppButton>
  </div>
</template>
