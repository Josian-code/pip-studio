<script setup lang="ts">
import { computed } from "vue";

import { AppButton } from "@/shared/ui/button";

defineOptions({ name: "AppPagination" });

const props = withDefaults(
  defineProps<{
    disabled?: boolean | undefined;
    limit?: number | undefined;
    loading?: boolean | undefined;
    offset?: number | undefined;
    total?: number | undefined;
  }>(),
  {
    limit: 20,
    offset: 0,
    total: 0,
  },
);

const emit = defineEmits<{
  change: [offset: number];
}>();

const safeLimit = computed(() => Math.max(1, Number(props.limit || 20)));
const safeOffset = computed(() => Math.max(0, Number(props.offset || 0)));
const safeTotal = computed(() => Math.max(0, Number(props.total || 0)));
const start = computed(() => (safeTotal.value <= 0 ? 0 : safeOffset.value + 1));
const end = computed(() => Math.min(safeOffset.value + safeLimit.value, safeTotal.value));
const prevDisabled = computed(() => props.disabled || props.loading || safeOffset.value <= 0);
const nextDisabled = computed(() => props.disabled || props.loading || safeOffset.value + safeLimit.value >= safeTotal.value);

function goPrev() {
  if (prevDisabled.value) return;
  emit("change", Math.max(0, safeOffset.value - safeLimit.value));
}

function goNext() {
  if (nextDisabled.value) return;
  emit("change", safeOffset.value + safeLimit.value);
}
</script>

<template>
  <div class="app-pagination" aria-label="分页">
    <span class="app-pagination-range">第 {{ start }} - {{ end }} 条，共 {{ safeTotal }} 条</span>
    <AppButton size="small" :disabled="prevDisabled" @click="goPrev">上一页</AppButton>
    <AppButton size="small" :disabled="nextDisabled" @click="goNext">下一页</AppButton>
  </div>
</template>

<style scoped>
.app-pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.app-pagination-range {
  color: rgb(103 103 112);
  font-size: 12px;
  line-height: 16px;
}
</style>
