<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { AppAutoComplete, AppTag } from "@/shared/ui";
import { listAdminPlatforms, type AdminPlatform } from "../api";
import { formatCount, labelOf } from "../model";

const props = withDefaults(
  defineProps<{
    disabled?: boolean;
    initialLifecycleStatus?: string | null;
    initialPlatformKey?: string | null;
    initialPlatformName?: string | null;
    modelValue?: number | null;
    placeholder?: string;
  }>(),
  { disabled: false, modelValue: null, placeholder: "搜索平台名称或 Platform Key" },
);

const emit = defineEmits<{
  "update:modelValue": [value: number | null];
  selected: [value: AdminPlatform | null];
}>();

const searchText = ref("");
const candidates = ref<AdminPlatform[]>([]);
const selected = ref<AdminPlatform | null>(null);
const loading = ref(false);
let searchTimer: number | undefined;
let requestId = 0;

function optionLabel(platform: AdminPlatform) {
  return `${platform.platformName} · ${platform.platformKey} · ${labelOf(platform.lifecycleStatus)} · ${formatCount(platform.availableHotlistChannelCount || platform.availableSubscriptionChannelCount || 0)} 个可用渠道`;
}

const options = computed(() => candidates.value.map((platform) => ({ label: optionLabel(platform), value: platform.platformId })));

function initialPlatform(): AdminPlatform | null {
  if (!props.modelValue || (!props.initialPlatformName && !props.initialPlatformKey)) return null;
  return {
    platformId: props.modelValue,
    platformKey: props.initialPlatformKey || "",
    platformName: props.initialPlatformName || props.initialPlatformKey || "未命名平台",
    lifecycleStatus: props.initialLifecycleStatus || "unknown",
  };
}

function applySelected(platform: AdminPlatform | null) {
  selected.value = platform;
  searchText.value = platform ? optionLabel(platform) : "";
  emit("update:modelValue", platform?.platformId ?? null);
  emit("selected", platform);
}

async function loadCandidates(keyword = "") {
  const currentRequest = ++requestId;
  loading.value = true;
  try {
    const page = await listAdminPlatforms({ keyword: keyword.trim(), limit: 12, offset: 0 });
    if (currentRequest !== requestId) return;
    candidates.value = page.records || [];
    const current = candidates.value.find((platform) => platform.platformId === props.modelValue);
    if (current && selected.value?.platformId !== current.platformId) {
      selected.value = current;
      searchText.value = optionLabel(current);
      emit("selected", current);
    }
  } finally {
    if (currentRequest === requestId) loading.value = false;
  }
}

function scheduleSearch(value: string) {
  searchText.value = value;
  if (selected.value && value !== optionLabel(selected.value)) {
    selected.value = null;
    emit("update:modelValue", null);
    emit("selected", null);
  }
  if (searchTimer) window.clearTimeout(searchTimer);
  searchTimer = window.setTimeout(() => void loadCandidates(value), 220);
}

function selectByLabel(value: string) {
  const platform = candidates.value.find((candidate) => optionLabel(candidate) === value) || null;
  applySelected(platform);
}

watch(
  () => [props.modelValue, props.initialPlatformName, props.initialPlatformKey, props.initialLifecycleStatus] as const,
  () => {
    if (!props.modelValue) {
      selected.value = null;
      searchText.value = "";
      return;
    }
    if (selected.value?.platformId === props.modelValue) return;
    const initial = initialPlatform();
    if (initial) {
      selected.value = initial;
      searchText.value = optionLabel(initial);
    }
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  if (searchTimer) window.clearTimeout(searchTimer);
});
</script>

<template>
  <div class="platform-picker">
    <AppAutoComplete
      :value="searchText"
      :options="options"
      :disabled="disabled"
      :placeholder="loading ? '正在搜索平台…' : placeholder"
      @update:value="searchText = String($event || '')"
      @search="scheduleSearch"
      @change="selectByLabel"
      @focus="loadCandidates(searchText)"
    />
    <div v-if="selected" class="platform-picker-selection">
      <strong>{{ selected.platformName }}</strong>
      <span>{{ selected.platformKey }}</span>
      <AppTag :color="selected.lifecycleStatus === 'active' ? 'green' : 'orange'">{{ labelOf(selected.lifecycleStatus) }}</AppTag>
    </div>
  </div>
</template>

<style scoped>
.platform-picker { display: grid; gap: 7px; }
.platform-picker-selection { display: flex; min-width: 0; align-items: center; gap: 8px; color: #737782; font-size: 12px; }
.platform-picker-selection strong { overflow: hidden; color: #292d35; text-overflow: ellipsis; white-space: nowrap; }
.platform-picker-selection span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
