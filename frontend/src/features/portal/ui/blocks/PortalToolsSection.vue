<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from "vue";
import type { StyleValue } from "vue";

import { portalToolGroups } from "../../config/portal-content";
import { usePortalDeferredAssets } from "../../model/usePortalDeferredAssets";

import "../styles/portal-tools.css";

const TOOL_WHEEL_GESTURE_THRESHOLD = 26;
const TOOL_WHEEL_GESTURE_IDLE_MS = 170;
const TOOL_WHEEL_HORIZONTAL_RATIO = 0.72;
const TOOL_WHEEL_MIN_FRAME_DELTA = 0.6;
const TOOL_WHEEL_REARM_AFTER_MS = 260;
const TOOL_WHEEL_REARM_MIN_DELTA = 10;
const TOOL_WHEEL_REARM_GROWTH = 1.8;
const TOOL_WHEEL_REARM_EXTRA_DELTA = 5;

const activeToolPage = ref(0);
const { assetTarget, assetsReady } = usePortalDeferredAssets();

let toolWheelDeltaX = 0;
let toolWheelDeltaY = 0;
let toolWheelTimer = 0;
let toolWheelHasNavigated = false;
let toolLastWheelAbsX = 0;
let toolWheelNavigatedAt = 0;

const activeToolGroup = computed(() => portalToolGroups[activeToolPage.value] ?? portalToolGroups[0]);
const activeToolCards = computed(() => activeToolGroup.value?.cards ?? []);
const activeToolLayout = computed(() => activeToolGroup.value?.layout ?? "layout-0");
const activeToolShowsSummary = computed(() => activeToolGroup.value?.showSummary !== false);

function normalizeToolPage(pageIndex: number): number {
  if (portalToolGroups.length === 0) return 0;
  return ((pageIndex % portalToolGroups.length) + portalToolGroups.length) % portalToolGroups.length;
}

function setToolPage(pageIndex: number): void {
  activeToolPage.value = normalizeToolPage(pageIndex);
}

function normalizeWheelDelta(event: WheelEvent, axis: "x" | "y"): number {
  const value = axis === "x" ? event.deltaX : event.deltaY;
  if (event.deltaMode === WheelEvent.DOM_DELTA_LINE) return value * 16;
  if (event.deltaMode === WheelEvent.DOM_DELTA_PAGE) return value * window.innerWidth;
  return value;
}

function resetToolWheelGesture(): void {
  toolWheelDeltaX = 0;
  toolWheelDeltaY = 0;
  toolWheelHasNavigated = false;
  toolLastWheelAbsX = 0;
  toolWheelNavigatedAt = 0;
}

function handleToolWheel(event: WheelEvent): void {
  const target = event.target instanceof Element ? event.target : null;
  if (target?.closest("a, button")) return;

  const deltaX = normalizeWheelDelta(event, "x");
  const deltaY = normalizeWheelDelta(event, "y");
  if (
    Math.abs(deltaX) <= Math.abs(deltaY) * TOOL_WHEEL_HORIZONTAL_RATIO ||
    Math.abs(deltaX) < TOOL_WHEEL_MIN_FRAME_DELTA
  ) {
    return;
  }

  event.preventDefault();
  const now = window.performance.now();
  const absX = Math.abs(deltaX);
  if (toolWheelHasNavigated) {
    const canRearmByForce =
      now - toolWheelNavigatedAt > TOOL_WHEEL_REARM_AFTER_MS &&
      absX >= TOOL_WHEEL_REARM_MIN_DELTA &&
      absX >= Math.max(toolLastWheelAbsX * TOOL_WHEEL_REARM_GROWTH, toolLastWheelAbsX + TOOL_WHEEL_REARM_EXTRA_DELTA);
    if (canRearmByForce) {
      toolWheelDeltaX = 0;
      toolWheelDeltaY = 0;
      toolWheelHasNavigated = false;
      toolWheelNavigatedAt = 0;
    }
  }

  toolLastWheelAbsX = absX;
  window.clearTimeout(toolWheelTimer);
  toolWheelTimer = window.setTimeout(resetToolWheelGesture, TOOL_WHEEL_GESTURE_IDLE_MS);

  if (toolWheelHasNavigated) return;

  toolWheelDeltaX += deltaX;
  toolWheelDeltaY += deltaY;

  if (
    Math.abs(toolWheelDeltaX) < TOOL_WHEEL_GESTURE_THRESHOLD ||
    Math.abs(toolWheelDeltaX) <= Math.abs(toolWheelDeltaY) * TOOL_WHEEL_HORIZONTAL_RATIO
  ) {
    return;
  }

  setToolPage(activeToolPage.value + (toolWheelDeltaX > 0 ? 1 : -1));
  toolWheelHasNavigated = true;
  toolWheelNavigatedAt = now;
  toolWheelDeltaX = 0;
  toolWheelDeltaY = 0;
}

function toolCardStyle(asset: string | undefined): StyleValue {
  return { "--tool-image": assetsReady.value && asset ? `url('${asset}')` : "none" };
}

onBeforeUnmount(() => {
  window.clearTimeout(toolWheelTimer);
});
</script>

<template>
  <section class="tools-section" id="tools" data-nav="light">
    <div class="tools-wrap">
      <header class="tools-head reveal">
        <h2>工具成阵，创作有序</h2>
        <p>写作、图片、视频、音频、音乐和发布工具，按类型快速进入。</p>
      </header>
      <div ref="assetTarget" class="tools-panel reveal" @wheel="handleToolWheel">
        <div class="tool-cats" id="toolCats">
          <button
            v-for="(group, index) in portalToolGroups"
            :key="group.category"
            :class="['tool-cat', { 'is-active': index === activeToolPage }]"
            type="button"
            @click="setToolPage(index)"
          >
            {{ group.category }}
          </button>
        </div>
        <div :class="['tool-grid', activeToolLayout]" id="toolGrid">
          <article
            v-for="card in activeToolCards"
            :key="card.title"
            :class="[
              'tool-card',
              card.size,
              card.tone,
              card.motif,
              { 'has-tool-image': card.asset, 'is-title-only': !activeToolShowsSummary },
            ]"
            :style="toolCardStyle(card.asset)"
          >
            <h3>{{ card.title }}</h3>
            <p v-if="activeToolShowsSummary">{{ card.summary }}</p>
          </article>
        </div>
        <div class="tool-pager" aria-label="工具分页">
          <button
            class="tool-page-btn"
            id="toolPrev"
            type="button"
            aria-label="上一页工具"
            @click="setToolPage(activeToolPage - 1)"
          >
            ←
          </button>
          <span class="tool-page-count" id="toolPageCount"
            >{{ activeToolPage + 1 }} / {{ portalToolGroups.length }}</span
          >
          <button
            class="tool-page-btn"
            id="toolNext"
            type="button"
            aria-label="下一页工具"
            @click="setToolPage(activeToolPage + 1)"
          >
            →
          </button>
        </div>
      </div>
    </div>
  </section>
</template>
