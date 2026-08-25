<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';

import { Select } from 'ant-design-vue';

import type { AdminPlatform } from '#/features/inspiration/api';
import { listAdminPlatforms } from '#/features/inspiration/api';
import { formatCount } from '#/features/inspiration/model';

const props = withDefaults(
  defineProps<{
    disabled?: boolean;
    initialPlatformKey?: null | string;
    initialPlatformName?: null | string;
    modelValue?: null | number;
    placeholder?: string;
  }>(),
  {
    disabled: false,
    initialPlatformKey: null,
    initialPlatformName: null,
    modelValue: null,
    placeholder: '搜索平台名称或 Platform Key',
  },
);

const emit = defineEmits<{
  selected: [AdminPlatform | null];
  'update:modelValue': [null | number];
}>();

const candidates = ref<AdminPlatform[]>([]);
const loading = ref(false);
let requestId = 0;
let searchTimer: number | undefined;

function optionLabel(platform: AdminPlatform) {
  const hotlistCount = formatCount(platform.availableHotlistChannelCount ?? 0);
  const subscriptionCount = formatCount(
    platform.availableSubscriptionChannelCount ?? 0,
  );
  const visibility = platform.catalogVisible === false ? '前台隐藏' : '前台显示';
  return `${platform.platformName} · ${platform.platformKey} · ${visibility} · 热榜 ${hotlistCount} / 订阅 ${subscriptionCount} 可用`;
}

const options = computed(() =>
  candidates.value.map((platform) => ({
    label: optionLabel(platform),
    value: platform.platformId,
  })),
);

function currentPlaceholderPlatform(): AdminPlatform | null {
  if (
    !props.modelValue ||
    (!props.initialPlatformKey && !props.initialPlatformName)
  ) {
    return null;
  }
  return {
    platformId: props.modelValue,
    platformKey: props.initialPlatformKey || '',
    platformName:
      props.initialPlatformName || props.initialPlatformKey || '未命名平台',
  };
}

async function loadCandidates(keyword = '') {
  const currentRequestId = ++requestId;
  loading.value = true;
  try {
    const page = await listAdminPlatforms({
      keyword: keyword.trim(),
      limit: 12,
      offset: 0,
    });
    if (currentRequestId !== requestId) return;
    const records = page.records || [];
    const current = currentPlaceholderPlatform();
    candidates.value =
      current && !records.some((item) => item.platformId === current.platformId)
        ? [current, ...records]
        : records;
  } finally {
    if (currentRequestId === requestId) loading.value = false;
  }
}

function handleChange(value: unknown) {
  const nextValue = typeof value === 'number' ? value : null;
  const platform =
    candidates.value.find((item) => item.platformId === nextValue) || null;
  emit('update:modelValue', nextValue);
  emit('selected', platform);
}

function scheduleSearch(value: string) {
  if (searchTimer) window.clearTimeout(searchTimer);
  searchTimer = window.setTimeout(() => void loadCandidates(value), 220);
}

watch(
  () => [
    props.modelValue,
    props.initialPlatformKey,
    props.initialPlatformName,
  ],
  () => {
    const current = currentPlaceholderPlatform();
    if (
      current &&
      !candidates.value.some((item) => item.platformId === current.platformId)
    ) {
      candidates.value = [current, ...candidates.value];
    }
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  if (searchTimer) window.clearTimeout(searchTimer);
});
</script>

<template>
  <Select
    allow-clear
    class="w-full"
    :disabled="disabled"
    :filter-option="false"
    :loading="loading"
    :options="options"
    :placeholder="placeholder"
    show-search
    :value="modelValue ?? undefined"
    @change="handleChange"
    @focus="loadCandidates('')"
    @search="scheduleSearch"
  />
</template>
