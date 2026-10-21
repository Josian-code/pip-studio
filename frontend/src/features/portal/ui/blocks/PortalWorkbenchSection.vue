<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from "vue";
import type { StyleValue } from "vue";

import { portalWorkbenchTabs } from "../../config/portal-content";
import { usePortalDeferredAssets } from "../../model/usePortalDeferredAssets";

import "../styles/portal-workbench.css";

const WORKBENCH_WHEEL_GESTURE_THRESHOLD = 26;
const WORKBENCH_WHEEL_GESTURE_IDLE_MS = 170;
const WORKBENCH_WHEEL_HORIZONTAL_RATIO = 0.72;
const WORKBENCH_WHEEL_MIN_FRAME_DELTA = 0.6;
const WORKBENCH_WHEEL_REARM_AFTER_MS = 260;
const WORKBENCH_WHEEL_REARM_MIN_DELTA = 10;
const WORKBENCH_WHEEL_REARM_GROWTH = 1.8;
const WORKBENCH_WHEEL_REARM_EXTRA_DELTA = 5;

const initialWorkbench = portalWorkbenchTabs[0];
const activeWorkbenchIndex = ref(0);
const { assetTarget, assetsReady } = usePortalDeferredAssets();
const activeWorkbench = computed(() => portalWorkbenchTabs[activeWorkbenchIndex.value] ?? initialWorkbench);
const activeWorkbenchTitle = computed(() => activeWorkbench.value?.title ?? "");
const activeWorkbenchText = computed(() => activeWorkbench.value?.text ?? "");
const activeWorkbenchRole = computed(() => activeWorkbench.value?.label ?? "");
const activeWorkbenchResults = computed(() => activeWorkbench.value?.results ?? []);
let workbenchWheelDeltaX = 0;
let workbenchWheelDeltaY = 0;
let workbenchWheelTimer = 0;
let workbenchWheelHasNavigated = false;
let workbenchLastWheelAbsX = 0;
let workbenchWheelNavigatedAt = 0;

function workbenchStyle(asset: string | undefined): StyleValue {
  return { "--workbench-image": assetsReady.value && asset ? `url('${asset}')` : "none" };
}

function activateWorkbench(index: number): void {
  activeWorkbenchIndex.value = index;
}

function stepWorkbench(direction: 1 | -1): void {
  if (portalWorkbenchTabs.length <= 1) return;
  activeWorkbenchIndex.value =
    (activeWorkbenchIndex.value + direction + portalWorkbenchTabs.length) % portalWorkbenchTabs.length;
}

function normalizeWheelDelta(event: WheelEvent, axis: "x" | "y"): number {
  const value = axis === "x" ? event.deltaX : event.deltaY;
  if (event.deltaMode === WheelEvent.DOM_DELTA_LINE) return value * 16;
  if (event.deltaMode === WheelEvent.DOM_DELTA_PAGE) return value * window.innerWidth;
  return value;
}

function resetWorkbenchWheelGesture(): void {
  workbenchWheelDeltaX = 0;
  workbenchWheelDeltaY = 0;
  workbenchWheelHasNavigated = false;
  workbenchLastWheelAbsX = 0;
  workbenchWheelNavigatedAt = 0;
}

function handleWorkbenchWheel(event: WheelEvent): void {
  const deltaX = normalizeWheelDelta(event, "x");
  const deltaY = normalizeWheelDelta(event, "y");
  if (
    Math.abs(deltaX) <= Math.abs(deltaY) * WORKBENCH_WHEEL_HORIZONTAL_RATIO ||
    Math.abs(deltaX) < WORKBENCH_WHEEL_MIN_FRAME_DELTA
  ) {
    return;
  }

  event.preventDefault();
  const now = window.performance.now();
  const absX = Math.abs(deltaX);
  if (workbenchWheelHasNavigated) {
    const canRearmByForce =
      now - workbenchWheelNavigatedAt > WORKBENCH_WHEEL_REARM_AFTER_MS &&
      absX >= WORKBENCH_WHEEL_REARM_MIN_DELTA &&
      absX >=
        Math.max(
          workbenchLastWheelAbsX * WORKBENCH_WHEEL_REARM_GROWTH,
          workbenchLastWheelAbsX + WORKBENCH_WHEEL_REARM_EXTRA_DELTA
        );
    if (canRearmByForce) {
      workbenchWheelDeltaX = 0;
      workbenchWheelDeltaY = 0;
      workbenchWheelHasNavigated = false;
      workbenchWheelNavigatedAt = 0;
    }
  }

  workbenchLastWheelAbsX = absX;
  window.clearTimeout(workbenchWheelTimer);
  workbenchWheelTimer = window.setTimeout(resetWorkbenchWheelGesture, WORKBENCH_WHEEL_GESTURE_IDLE_MS);

  if (workbenchWheelHasNavigated) return;

  workbenchWheelDeltaX += deltaX;
  workbenchWheelDeltaY += deltaY;

  if (
    Math.abs(workbenchWheelDeltaX) < WORKBENCH_WHEEL_GESTURE_THRESHOLD ||
    Math.abs(workbenchWheelDeltaX) <= Math.abs(workbenchWheelDeltaY) * WORKBENCH_WHEEL_HORIZONTAL_RATIO
  ) {
    return;
  }

  stepWorkbench(workbenchWheelDeltaX > 0 ? 1 : -1);
  workbenchWheelHasNavigated = true;
  workbenchWheelNavigatedAt = now;
  workbenchWheelDeltaX = 0;
  workbenchWheelDeltaY = 0;
}

onBeforeUnmount(() => {
  window.clearTimeout(workbenchWheelTimer);
});
</script>

<template>
  <section class="workbench-section" id="workbench" data-nav="dark">
    <div class="workbench-wrap">
      <header class="workbench-head reveal">
        <h2>起点不同，平台不限</h2>
        <p>不是你先学运营，而是平台把你的经历、兴趣和专业变成可发布的内容资产。</p>
      </header>
      <div class="workbench-tabs reveal" id="workbenchTabs" @wheel="handleWorkbenchWheel">
        <button
          v-for="(tab, index) in portalWorkbenchTabs"
          :key="tab.label"
          :class="['workbench-tab', { 'is-active': index === activeWorkbenchIndex }]"
          type="button"
          :data-tab="index"
          @click="activateWorkbench(index)"
        >
          {{ tab.label }}
        </button>
      </div>
      <div
        ref="assetTarget"
        class="workbench-shell reveal"
        :style="workbenchStyle(activeWorkbench?.asset)"
        @wheel="handleWorkbenchWheel"
      >
        <div class="workbench-stage">
          <div class="workbench-copy">
            <span class="workbench-role" id="workbenchRole">{{ activeWorkbenchRole }}</span>
            <h3 id="workbenchTitle">{{ activeWorkbenchTitle }}</h3>
            <p id="workbenchText">{{ activeWorkbenchText }}</p>
          </div>
          <div class="workbench-visual" aria-live="polite">
            <div class="workbench-result-stack">
              <div v-for="(result, index) in activeWorkbenchResults" :key="result.label" class="workbench-result-row">
                <span :id="`workbenchResultLabel${index}`">{{ result.label }}</span>
                <strong :id="`workbenchResultValue${index}`">{{ result.value }}</strong>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>
