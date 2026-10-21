<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { usePreferredReducedMotion } from "@vueuse/core";
import { gsap } from "gsap";
import { Search } from "lucide-vue-next";
import { PlatformLogo, platformEntries, platformPickerEntries } from "@/entities/platform";
import { AppButton, AppInput } from "@/shared/ui";
import type { AccountConfigTab } from "../types";
import type { WorkspacePlatformSummary } from "../api/account-directory.api";
import { platformAccountAddBlocker } from "../lib/platformDirectory";
import { useWorkspacePlatformContext } from "../model/runtime/useWorkspacePlatformContext";
import { useAccountDirectoryStore } from "../model/state/account-directory.store";

const props = defineProps<{ workspaceId: string | number | null | undefined; visible: boolean; readonly?: boolean; title?: string | undefined }>();
const emit = defineEmits<{ select: [platform: WorkspacePlatformSummary, configTab?: AccountConfigTab] }>();
const directory = useAccountDirectoryStore();
const query = ref("");
const selectedKey = ref("");
// 与创作入口共用展示清单；新增账号的真实门禁在选中后读取。
const records = computed(() => {
  const keyword = query.value.trim().toLowerCase();
  return platformPickerEntries.filter((entry) => `${entry.label} ${entry.key}${entry.key === "wechat-official" ? " 贴图号 视频号" : ""}`.toLowerCase().includes(keyword));
});
const selectedEntry = computed(() => platformEntries.find((entry) => entry.key === selectedKey.value));
const { platform, loading, error, load } = useWorkspacePlatformContext(() => ({
  workspaceId: props.workspaceId, platformKey: selectedEntry.value?.platformKey ?? selectedKey.value,
  visible: props.visible && !props.readonly, revision: directory.revision,
}));
const selectionMessage = computed(() => {
  if (!selectedKey.value || loading.value) return "";
  if (error.value) return error.value;
  const name = platformEntries.find((entry) => entry.key === selectedKey.value)?.label;
  return platform.value ? platformAccountAddBlocker(platform.value) : `${name}尚未配置，暂不可新增账号`;
});
watch(loading, (pending) => {
  if (!pending && props.visible && !props.readonly && platform.value && !platformAccountAddBlocker(platform.value)) {
    if (selectedEntry.value?.contentType === "image") emit("select", platform.value, "sticker");
    else emit("select", platform.value);
  }
});
watch(() => [props.workspaceId, props.visible], () => { selectedKey.value = ""; query.value = ""; });
const grid = ref<HTMLElement | null>(null);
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
  if (selectedKey.value === key) void load();
  else selectedKey.value = key;
}
</script>

<template>
  <div class="account-platform-picker" :aria-busy="loading">
    <form class="studio-workspace-search-group account-platform-search" role="search" aria-label="搜索发布平台" @submit.prevent>
      <label class="studio-workspace-search">
        <Search aria-hidden="true" />
        <AppInput v-model:value="query" type="search" :maxlength="100" placeholder="搜索平台名称" aria-label="搜索平台名称" />
      </label>
      <AppButton type="primary" html-type="submit" class="account-platform-search-button">搜索</AppButton>
    </form>
    <div class="account-platform-stage">
      <h2 v-if="title" class="account-platform-title">{{ title }}</h2>
      <div v-if="records.length" ref="grid" class="account-platform-picker-grid">
        <AppButton v-for="platform in records" :key="platform.key" type="text"
          class="account-platform-choice" :disabled="readonly || loading || !workspaceId"
          :title="platform.label" @click="choose(platform.key)"
          @pointerenter="hoverLogo($event, true)" @pointerleave="hoverLogo($event, false)">
          <PlatformLogo :entry="platform" />
          <strong>{{ platform.label }}</strong>
        </AppButton>
      </div>
      <p v-else class="account-platform-empty">{{ query.trim() ? "没有匹配的平台" : "暂无开放的平台" }}</p>
    </div>
    <p v-if="loading" class="account-platform-empty" role="status">正在读取平台配置</p>
    <div v-else-if="selectionMessage" class="account-platform-empty" role="status">
      <p>{{ selectionMessage }}</p>
      <AppButton v-if="error" @click="load">重新读取</AppButton>
    </div>
  </div>
</template>

<style scoped>
.account-platform-picker { display: flex; flex: 1; flex-direction: column; gap: 24px; width: 100%; min-width: 0; }
.account-platform-search { --studio-workspace-search-input-width: 288px; }
.account-platform-search-button { height: 42px; border-radius: var(--studio-ui-radius-pill); }
.account-platform-stage { display: grid; flex: 1 0 auto; min-height: 240px; align-content: center; justify-items: center; gap: 32px; padding: 24px 0; }
.account-platform-title { margin: 0; font-size: 22px; font-weight: 600; line-height: 30px; text-align: center; }
.account-platform-picker-grid { display: grid; width: min(100%, 1400px); grid-template-columns: repeat(10, minmax(0, 1fr)); gap: 32px 20px; }
.account-platform-choice.app-button { display: flex; width: 100%; height: auto; min-height: 96px; min-width: 0; flex-direction: column; gap: 8px; padding: 8px 4px; border: 0; background: transparent; box-shadow: none; }
.account-platform-choice.app-button:hover { background: transparent; box-shadow: none; }
.account-platform-choice:focus-visible { outline: 2px solid var(--studio-ui-primary, #6755e8); outline-offset: 4px; }
.account-platform-choice :deep(.platform-logo-vue),
.account-platform-choice :deep(.platform-logo-vue.has-image[data-tone]) { width: 64px; height: 64px; border-radius: 0; background: transparent; box-shadow: none; transition: none; }
.account-platform-choice :deep(.platform-logo-vue.has-image img) { border-radius: 0; background: transparent; clip-path: none; object-fit: contain; }
.account-platform-choice strong { max-width: 100%; overflow: hidden; font-size: 14px; font-weight: 500; line-height: 20px; text-overflow: ellipsis; white-space: nowrap; }
.account-platform-empty { margin: 0; padding: 24px 0; color: #68737d; font-size: 14px; line-height: 20px; text-align: center; }
@media (width <= 1200px) {
  .account-platform-picker-grid { grid-template-columns: repeat(5, minmax(0, 1fr)); }
}
@media (width <= 640px) {
  .account-platform-picker-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 24px 8px; }
}
</style>
