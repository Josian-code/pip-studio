<script setup lang="ts">
import { computed } from "vue";
import { CalendarClock, CircleUserRound, Target } from "lucide-vue-next";
import { findPlatformEntry, PlatformLogo } from "@/entities/platform";
import type { PlatformEntry } from "@/entities/platform";
import type { PlatformAccountSummary } from "../api";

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
}>(), {
  platformEntry: null,
  disabled: false,
  selected: false,
  draggable: false,
  dragging: false,
  dropTarget: false,
  statusLabel: "",
  statusTitle: "计划",
  interactive: true,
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
  props.account.topicPreview.length
    ? props.account.topicPreview.slice(0, 2).join(" / ")
    : props.account.audienceSummary || "未设置定位");
const statusText = computed(() => props.statusLabel || (props.account.active ? "当前使用" : "可切换账号"));

function activate() {
  if (props.disabled || !props.interactive) return;
  emit("activate");
}
</script>

<template>
  <article
    class="settings-account-card account-summary-card"
    :class="{
      'is-selected': selected,
      'is-disabled': disabled,
      'is-dragging': dragging,
      'is-drop-target': dropTarget,
    }"
    :aria-disabled="disabled || undefined"
    :aria-label="interactive ? `选择${account.name || '未命名'}账号` : undefined"
    :draggable="draggable"
    :role="interactive ? 'button' : undefined"
    :tabindex="interactive && !disabled ? 0 : undefined"
    @click="activate"
    @keydown.enter.prevent="activate"
    @keydown.space.prevent="activate"
    @dragstart="emit('drag-start', $event)"
    @dragover="emit('drag-over', $event)"
    @drop="emit('drop', $event)"
    @dragend="emit('drag-end')"
  >
    <PlatformLogo
      v-if="resolvedPlatformEntry"
      class="settings-account-platform-watermark"
      :entry="resolvedPlatformEntry"
      aria-hidden="true"
    />
    <div class="settings-account-card-top">
      <span class="settings-account-avatar" aria-hidden="true">
        <span>{{ initial }}</span>
      </span>
      <div class="settings-account-title">
        <strong>{{ account.name || "未命名账号" }}</strong>
        <span>{{ account.active ? "当前账号" : account.platformName }}</span>
      </div>
    </div>

    <dl class="settings-account-meta">
      <div>
        <dt>
          <CircleUserRound />
          <span>账号标识</span>
        </dt>
        <dd>{{ account.externalIdentityHint || "未设置" }}</dd>
      </div>
      <div>
        <dt>
          <Target />
          <span>定位</span>
        </dt>
        <dd>{{ topicLabel }}</dd>
      </div>
      <div>
        <dt>
          <CalendarClock />
          <span>{{ statusTitle }}</span>
        </dt>
        <dd>{{ statusText }}</dd>
      </div>
    </dl>

    <div v-if="$slots['actions']" class="settings-account-card-foot" data-account-card-action @click.stop>
      <slot name="actions" />
    </div>
  </article>
</template>

<style src="../styles/AccountSummaryCard.css"></style>
