<script setup lang="ts">
import { computed } from "vue";
import { RefreshCw } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";
import type { InspirationContentStatus } from "../../api";

const props = defineProps<{
  loading?: boolean | undefined;
  message?: string | undefined;
  retryable?: boolean | undefined;
  status: InspirationContentStatus;
}>();

const emit = defineEmits<{ retry: [] }>();

const statusText = computed(() => props.message || ({
  unavailable: "无法获取原文，可通过查看原文访问来源页面。",
  fetching: "正在获取原文。",
  ready: "",
}[props.status] || ""));
</script>

<template>
  <div
    v-if="status !== 'ready'"
    class="inspiration-content-status"
    :class="`is-${status}`"
  >
    <span>{{ statusText }}</span>
    <AppButton
      v-if="status === 'unavailable' && retryable !== false"
      type="text"
      size="small"
      :loading="loading"
      @click="emit('retry')"
    >
      <RefreshCw aria-hidden="true" />
      重新获取
    </AppButton>
  </div>
</template>
