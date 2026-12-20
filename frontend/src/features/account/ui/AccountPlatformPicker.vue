<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useIntersectionObserver, usePreferredReducedMotion } from "@vueuse/core";
import { gsap } from "gsap";
import { Search } from "lucide-vue-next";
import { PlatformLogo } from "@/entities/platform";
import { AppButton, AppInput } from "@/shared/ui";
import type { AccountConfigTab } from "../types";
import type { WorkspacePlatformSummary } from "../api/account-directory.api";
import { platformAccountAddBlocker, platformDeliveryNotice, platformDirectoryEntry } from "../lib/platformDirectory";
import { useAccountPlatformPicker } from "../model/runtime/useAccountPlatformPicker";
import { useWorkspacePlatformContext } from "../model/runtime/useWorkspacePlatformContext";
import { useAccountDirectoryStore } from "../model/state/account-directory.store";

const props = defineProps<{ workspaceId: string | number | null | undefined; visible: boolean; readonly?: boolean; title?: string | undefined }>();
const emit = defineEmits<{ select: [platform: WorkspacePlatformSummary, configTab?: AccountConfigTab] }>();
const directory = useAccountDirectoryStore();
const selectedKey = ref("");
// 按接口单页上限展示目录，超出时在页面或弹窗底部继续追加。
const catalog = useAccountPlatformPicker(() => ({
  workspaceId: props.workspaceId, visible: props.visible, onlyMine: false, revision: directory.revision,
}), 100);
const { query } = catalog;
const records = computed(() => catalog.records.value.map((item) => ({
  ...platformDirectoryEntry(item), blocker: platformAccountAddBlocker(item),
  recordingOnly: Boolean(platformDeliveryNotice(item)),
})));
const selectedEntry = computed(() => records.value.find((entry) => entry.key === selectedKey.value));
const { platform, loading, error, load } = useWorkspacePlatformContext(() => ({
  workspaceId: props.workspaceId, platformKey: selectedKey.value,
  visible: props.visible && !props.readonly, revision: directory.revision,
}));
const selectionMessage = computed(() => {
  if (!selectedKey.value || loading.value) return "";
  if (error.value) return error.value;
  const name = selectedEntry.value?.label || selectedKey.value;
  return platform.value ? platformAccountAddBlocker(platform.value) : `${name}尚未配置，暂不可新增账号`;
});
watch(loading, (pending) => {
  if (!pending && props.visible && !props.readonly && platform.value && !platformAccountAddBlocker(platform.value)) {
    emit("select", platform.value);
  }
});
watch(() => [props.workspaceId, props.visible], () => { selectedKey.value = ""; query.value = ""; });
const grid = ref<HTMLElement | null>(null);
const more = ref<HTMLElement | null>(null);
useIntersectionObserver(more, ([entry]) => {
  if (entry?.isIntersecting && props.visible && !catalog.error.value) void catalog.loadMore();
}, { rootMargin: "120px" });
const reducedMotion = usePreferredReducedMotion();

function resetLogos() {
  if (!grid.value) return;
  gsap.to(grid.value?.querySelectorAll(".platform-logo-vue") ?? [], {
    scale: 1, y: 0, duration: reducedMotion.value === "reduce" ? 0 : 0.25, overwrite: true,
  });
}

function hoverLogo(event: PointerEvent, hovered: boolean) {
  if (event.pointerType !== "mouse" || reducedMotion.value === "reduce") return;
  const button = event.currentTarget as HTMLButtonElement;
  if (hovered && button.disabled) return;
  gsap.to(button.querySelector(".platform-logo-vue"), {
    scale: hovered ? 1.45 : 1, y: hovered ? -12 : 0, duration: 0.25, ease: "power3.out", overwrite: true,
  });
}

watch(reducedMotion, resetLogos);
watch([records, loading], () => gsap.killTweensOf(grid.value?.querySelectorAll(".platform-logo-vue") ?? []), { flush: "pre" });
onBeforeUnmount(() => gsap.killTweensOf(grid.value?.querySelectorAll(".platform-logo-vue") ?? []));

function choose(key: string) {
  if (props.readonly || !props.visible || !props.workspaceId || loading.value) return;
  if (records.value.find((entry) => entry.key === key)?.blocker) return;
  if (selectedKey.value === key) void load();
  else selectedKey.value = key;
}
</script>

<template>
  <div class="account-platform-picker" :aria-busy="loading || catalog.loading.value">
    <form class="studio-workspace-search-group account-platform-search" role="search" aria-label="搜索发布平台" @submit.prevent="catalog.search">
      <label class="studio-workspace-search">
        <Search aria-hidden="true" />
        <AppInput v-model:value="query" type="search" :maxlength="100" placeholder="搜索平台名称" aria-label="搜索平台名称" />
      </label>
      <AppButton type="primary" html-type="submit" class="account-platform-search-button">搜索</AppButton>
    </form>
    <h2 v-if="title" class="account-platform-title">{{ title }}</h2>
    <div class="account-platform-stage">
      <div v-if="records.length" ref="grid" class="account-platform-picker-grid">
        <AppButton v-for="platform in records" :key="platform.key" type="text"
          class="account-platform-choice" :class="{ 'record-only': platform.recordingOnly }" :disabled="readonly || loading || !workspaceId || Boolean(platform.blocker)"
          :title="platform.blocker || (platform.recordingOnly ? `${platform.label}可添加账号，暂未开放发布` : platform.label)"
          @click="choose(platform.key)"
          @pointerenter="hoverLogo($event, true)" @pointerleave="hoverLogo($event, false)">
          <PlatformLogo :entry="platform" />
          <strong>{{ platform.label }}</strong>
          <span v-if="platform.blocker" class="platform-status">{{ platform.blocker }}</span>
          <span v-else-if="platform.recordingOnly" class="platform-status">暂未开放发布</span>
        </AppButton>
      </div>
      <p v-if="catalog.loading.value" class="account-platform-empty" role="status">正在读取平台…</p>
      <div v-else-if="catalog.error.value" class="account-platform-empty" role="alert">
        <p>{{ catalog.error.value }}</p>
        <AppButton @click="records.length ? catalog.loadMore() : catalog.load()">重新读取</AppButton>
      </div>
      <div v-else-if="catalog.hasMore.value" ref="more">
        <AppButton type="text" @click="catalog.loadMore">加载更多平台</AppButton>
      </div>
      <p v-else-if="!records.length" class="account-platform-empty">{{ query.trim() ? "没有匹配的平台" : "暂无开放的平台" }}</p>
    </div>
    <p v-if="loading" class="account-platform-empty" role="status">正在读取平台配置</p>
    <div v-else-if="selectionMessage" class="account-platform-empty" role="status">
      <p>{{ selectionMessage }}</p>
      <AppButton v-if="error" @click="load">重新读取</AppButton>
    </div>
  </div>
</template>

<style scoped>
.account-platform-picker {
  --platform-title-gap: clamp(36px, 5dvh, 56px);
  display: flex;
  flex-direction: column;
  width: 100%;
  min-width: 0;
}
.account-platform-workspace {
  display: grid;
  flex: 1;
  min-height: 0;
  grid-template-columns: minmax(0, 1fr);
  grid-template-rows: 1fr auto 1fr;
  container-type: inline-size;
}
.account-platform-workspace .account-platform-search,
.account-platform-workspace .account-platform-title {
  grid-area: 1 / 1;
}
.account-platform-workspace .account-platform-search { align-self: start; max-width: calc(50% - 124px); }
.account-platform-workspace .account-platform-title { align-self: end; justify-self: center; margin-top: 0; }
.account-platform-workspace .account-platform-stage { grid-row: 2; }
.account-platform-search { --studio-workspace-search-input-width: 288px; margin: 0; }
.account-platform-search-button { height: 42px; border-radius: var(--studio-ui-radius-pill); }
.account-platform-stage {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  justify-items: center;
  gap: 16px;
  padding: 0 8px;
  container-type: inline-size;
}
.account-platform-title { margin: 24px 0 var(--platform-title-gap); font-size: 22px; font-weight: 600; line-height: 30px; text-align: center; }
@container (width < 860px) {
  .account-platform-workspace .account-platform-search { max-width: 100%; }
  .account-platform-workspace .account-platform-title { margin-top: 58px; }
}
.account-platform-picker-grid {
  --platform-logo-size: clamp(40px, 6dvh, 64px);
  display: grid;
  width: min(100%, 1400px);
  grid-template-columns: repeat(auto-fill, minmax(min(86px, 100%), 1fr));
  gap: clamp(16px, calc(8dvh - 42px), 40px) 12px;
}
@container (width >= 844px) {
  .account-platform-picker-grid { grid-template-columns: repeat(9, minmax(0, 1fr)); }
}
.account-platform-choice.app-button { display: flex; justify-content: flex-start; width: 100%; height: auto; min-width: 0; flex-direction: column; gap: 6px; padding: 4px 0; border: 0; background: transparent; box-shadow: none; }
.account-platform-choice.app-button:hover { background: transparent; box-shadow: none; }
.account-platform-choice:focus-visible { outline: 2px solid var(--studio-ui-primary, #6755e8); outline-offset: 4px; }
.account-platform-choice :deep(.platform-logo-vue),
.account-platform-choice :deep(.platform-logo-vue.has-image[data-tone]) { width: var(--platform-logo-size); height: var(--platform-logo-size); border-radius: 0; background: transparent; box-shadow: none; transition: none; }
.account-platform-choice :deep(.platform-logo-vue.has-image img) { border-radius: 0; background: transparent; clip-path: none; object-fit: contain; }
.account-platform-choice:disabled :deep(.platform-logo-vue),
.account-platform-choice.record-only :deep(.platform-logo-vue) { filter: grayscale(1); opacity: .68; }
.account-platform-choice .platform-status { color: var(--studio-ui-text-secondary); white-space: normal; font-size: 12px; line-height: 16px; }
.account-platform-choice strong { max-width: 100%; overflow: hidden; font-size: 14px; font-weight: 500; line-height: 20px; text-overflow: ellipsis; white-space: nowrap; }
.account-platform-empty { margin: 0; padding: 24px 0; color: #68737d; font-size: 14px; line-height: 20px; text-align: center; }
@media (width <= 640px) {
  .account-platform-picker-grid { column-gap: 8px; }
}
</style>
