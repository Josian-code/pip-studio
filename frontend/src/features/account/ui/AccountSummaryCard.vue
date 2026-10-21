<script setup lang="ts">
import { computed } from "vue";
import { AppTag } from "@/shared/ui";
import { findPlatformEntry, PlatformLogo, resolvePlatformLogoUrl } from "@/entities/platform";
import type { PlatformEntry } from "@/entities/platform";
import type { PlatformAccountSummary } from "../api";
import { ACCOUNT_CONTENT_TYPE_LABELS } from "../config/account-profile.constant";

const props = withDefaults(defineProps<{
  account: PlatformAccountSummary;
  platformEntry?: PlatformEntry | null;
  disabled?: boolean;
  selected?: boolean;
  draggable?: boolean;
  dragging?: boolean;
  dropTarget?: boolean;
  statusLabel?: string;
  statusTitle?: string;
  interactive?: boolean;
  activationLabel?: string;
}>(), {
  platformEntry: null,
  disabled: false,
  selected: false,
  draggable: false,
  dragging: false,
  dropTarget: false,
  statusLabel: "",
  statusTitle: "连接",
  interactive: true,
  activationLabel: "",
});

const emit = defineEmits<{
  activate: [];
  "drag-start": [event: DragEvent];
  "drag-over": [event: DragEvent];
  drop: [event: DragEvent];
  "drag-end": [];
}>();

const resolvedPlatformEntry = computed(() =>
  props.platformEntry ?? findPlatformEntry(props.account.platformKey));
const initial = computed(() => String(props.account.name || props.account.platformName || "账").trim().slice(0, 1));
const topicLabel = computed(() =>
  props.account.positioningSummary || (props.account.topicPreview.length
    ? props.account.topicPreview.slice(0, 2).join(" / ")
    : props.account.audienceSummary || ""));
const contentColors: Record<string, string> = { article: "blue", image: "purple", video: "orange", audio: "green" };
const contentTypes = computed(() => (props.account.platformDeclaredContentTypes ?? [])
  .map((type) => ({ key: type, label: props.account.platformKey === "wechat_mp" && type === "article" ? "公众号文章"
    : props.account.platformKey === "wechat_mp" && type === "image" ? "公众号贴图" : ACCOUNT_CONTENT_TYPE_LABELS[type] || type,
    color: contentColors[type] })));

function activate() {
  if (props.disabled || !props.interactive) return;
  emit("activate");
}
</script>

<template>
  <article
    class="settings-account-card account-summary-card studio-card-base"
    :class="{
      'studio-card-base--interactive': interactive && !disabled,
      'studio-card-base--active': selected,
      'is-disabled': disabled,
      'studio-card-base--dragging': dragging,
      'studio-card-base--drop-target': dropTarget,
    }"
    :aria-disabled="disabled || undefined"
    :data-interactive="interactive && !disabled"
    :draggable="draggable"
    @click="activate"
    @dragstart="emit('drag-start', $event)"
    @dragover="emit('drag-over', $event)"
    @drop="emit('drop', $event)"
    @dragend="emit('drag-end')"
  >
    <PlatformLogo v-if="resolvedPlatformEntry" :entry="resolvedPlatformEntry" class="settings-account-watermark" aria-hidden="true" />
    <button v-if="interactive" type="button" class="settings-account-card-open" :disabled="disabled"
      :aria-label="activationLabel || `选择${account.name || '未命名'}账号`"
      :aria-pressed="activationLabel ? undefined : selected"
      @click.stop="activate" />
    <div class="settings-account-card-top">
      <span class="settings-account-avatar" aria-hidden="true">
        <img v-if="account.avatarUrl" :src="resolvePlatformLogoUrl(account.avatarUrl)" alt="" referrerpolicy="no-referrer" loading="lazy" class="h-full w-full rounded-full object-cover" />
        <span v-else>{{ initial }}</span>
      </span>
      <div class="settings-account-title">
        <strong :title="account.name || '未命名账号'">{{ account.name || "未命名账号" }}</strong>
        <span class="settings-account-platform">
          <span>{{ account.platformName }}</span>
        </span>
      </div>
      <div v-if="$slots['top-actions']" class="settings-account-card-top-actions" data-account-card-action @click.stop @keydown.stop>
        <slot name="top-actions" />
      </div>
    </div>

    <p v-if="topicLabel" class="settings-account-direction" :title="topicLabel">{{ topicLabel }}</p>
    <div class="settings-account-overview">
      <div class="settings-account-content-types" aria-label="支持的内容形式">
        <AppTag v-for="type in contentTypes" :key="type.key" :color="type.color">{{ type.label }}</AppTag>
      </div>
      <span v-if="statusLabel" class="settings-account-status" :aria-label="`${statusTitle}：${statusLabel}`">{{ statusLabel }}</span>
    </div>

  </article>
</template>

<style src="../styles/AccountSummaryCard.css"></style>
