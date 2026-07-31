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
  empty: "暂无可阅读原文。",
  fetching: "正在获取原文。",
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
      v-if="status === 'empty'"
      type="text"
      size="small"
      :loading="loading"
      @click="emit('retry')"
    >
      <RefreshCw aria-hidden="true" />
      获取原文
    </AppButton>
  </div>
</template>
