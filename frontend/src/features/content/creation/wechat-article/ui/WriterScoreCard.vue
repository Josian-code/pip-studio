<script setup lang="ts">
import { computed, type CSSProperties } from "vue";
import { X, ChevronDown, Edit3, Highlighter, LoaderCircle, Bot } from "lucide-vue-next";

import { AppButton, AppCard, AppDropdown, AppMenu, AppMenuItem, AppTag } from "@/shared/ui";
import type { ScoreColorRgb, WriterReduceEvent, WriterScoreCardProps } from "../types/articleWriterViewTypes";

const props = withDefaults(defineProps<Partial<WriterScoreCardProps>>(), {
  scoreTone: "",
  hasScore: false,
  compositeScore: null,
  postRefreshing: false,
  qualityChecking: false,
  qualityCheckDisabled: false,
  overlayEnabled: false,
  humanizing: false,
  humanizeDisabled: false,
  reduceTierOptions: () => [],
  scoreKicker: "",
  qualityPercent: 0,
  hasDistribution: false,
  distribution: () => ({}),
  humanizer: null,
  caption: "",
  qualityStale: false,
  paragraphs: () => [],
});

const emit = defineEmits<{
  "cancel-quality": [];
  "cancel-reduce": [];
  "refresh-quality": [];
  reduce: [event: WriterReduceEvent];
  "toggle-overlay": [];
}>();

const SCORE_COLOR_STOPS = [
  { value: 0, color: "#15803d" },
  { value: 24, color: "#16a34a" },
  { value: 32, color: "#eab308" },
  { value: 58, color: "#f97316" },
  { value: 100, color: "#dc2626" },
];

function clampNumber(value: unknown, min: number, max: number) {
  const number = Number(value);
  if (!Number.isFinite(number)) return min;
  return Math.min(max, Math.max(min, number));
}

function hexToRgb(hex: string): ScoreColorRgb {
  const value = String(hex || "").replace("#", "");
  return {
    r: parseInt(value.slice(0, 2), 16),
    g: parseInt(value.slice(2, 4), 16),
    b: parseInt(value.slice(4, 6), 16),
  };
}

function rgbToCss(rgb: ScoreColorRgb, alpha = 1) {
  return `rgba(${rgb.r}, ${rgb.g}, ${rgb.b}, ${alpha})`;
}

function mixRgb(left: ScoreColorRgb, right: ScoreColorRgb, ratio: number): ScoreColorRgb {
  const amount = clampNumber(ratio, 0, 1);
  return {
    r: Math.round(left.r + (right.r - left.r) * amount),
    g: Math.round(left.g + (right.g - left.g) * amount),
    b: Math.round(left.b + (right.b - left.b) * amount),
  };
}

function scoreColorForValue(score: unknown): ScoreColorRgb {
  const value = clampNumber(score, 0, 100);
  for (let index = 1; index < SCORE_COLOR_STOPS.length; index += 1) {
    const start = SCORE_COLOR_STOPS[index - 1];
    const end = SCORE_COLOR_STOPS[index];
    if (!start || !end) continue;
    if (value <= end.value) {
      const progress = (value - start.value) / Math.max(1, end.value - start.value);
      return mixRgb(hexToRgb(start.color), hexToRgb(end.color), progress);
    }
  }
  return hexToRgb(SCORE_COLOR_STOPS[SCORE_COLOR_STOPS.length - 1]?.color || "#8e8e93");
}

const scoreVisualStyle = computed<CSSProperties>(() => {
  if (!props.hasScore) return {};
  const score = clampNumber(props.qualityPercent, 0, 100);
  const scoreRgb = scoreColorForValue(score);
  const white = { r: 255, g: 255, b: 255 };
  const ink = { r: 29, g: 29, b: 31 };
  const soft = mixRgb(scoreRgb, white, 0.16);
  const deep = mixRgb(scoreRgb, ink, 0.1);
  return {
    "--score-left": `${score}%`,
    "--score-solid": rgbToCss(scoreRgb),
    "--score-gradient": `linear-gradient(135deg, ${rgbToCss(deep)} 0%, ${rgbToCss(scoreRgb)} 54%, ${rgbToCss(soft)} 100%)`,
    "--score-glow": rgbToCss(scoreRgb, 0.18),
  };
});
</script>

<template>
  <AppCard class="page-panel writer-score-card" :bordered="false">
    <template #title>AI 味评分</template>
    <div class="writer-score-panel writer-score-panel-full" :class="scoreTone" :style="scoreVisualStyle">
      <div class="writer-score-top">
        <div class="writer-score-meta">
          <span class="writer-score-kicker">得分</span>
          <div v-if="hasScore" class="writer-score-value">
            <strong :data-score="compositeScore">{{ compositeScore }}</strong>
            <span>/ 100</span>
          </div>
          <div v-else-if="postRefreshing" class="writer-score-placeholder is-loading">
            <span class="writer-score-spinner" aria-hidden="true"></span>
            <span>AI 味评分刷新中</span>
          </div>
          <div v-else class="writer-score-placeholder">
            <strong>--</strong>
          </div>
        </div>
      </div>
      <div class="writer-score-actions">
        <AppButton
          class="writer-score-action-btn"
          :class="{ 'is-cancelable': qualityChecking || postRefreshing }"
          size="small"
          :disabled="qualityCheckDisabled && !qualityChecking && !postRefreshing"
          @click="qualityChecking || postRefreshing ? emit('cancel-quality') : emit('refresh-quality')"
        >
          <template #icon>
            <span v-if="qualityChecking || postRefreshing" class="writer-score-running-icon" aria-hidden="true">
              <LoaderCircle class="writer-score-spinner-icon" />
              <X class="writer-score-stop-icon" />
            </span>
            <Bot v-else />
          </template>
          <span v-if="qualityChecking || postRefreshing" class="writer-score-action-label">
            <span class="writer-score-label-running">检测中</span>
            <span class="writer-score-label-stop">停止</span>
          </span>
          <span v-else>AIGC检测</span>
        </AppButton>
        <AppButton
          size="small"
          :type="overlayEnabled ? 'primary' : 'default'"
          :disabled="qualityCheckDisabled"
          @click="emit('toggle-overlay')"
        >
          <template #icon><Highlighter /></template>
          AIGC标记
        </AppButton>
        <AppButton
          v-if="humanizing"
          class="writer-score-action-btn is-cancelable"
          size="small"
          @click="emit('cancel-reduce')"
        >
          <template #icon>
            <span class="writer-score-running-icon" aria-hidden="true">
              <LoaderCircle class="writer-score-spinner-icon" />
              <X class="writer-score-stop-icon" />
            </span>
          </template>
          <span class="writer-score-action-label">
            <span class="writer-score-label-running">降AIGC中</span>
            <span class="writer-score-label-stop">停止</span>
          </span>
        </AppButton>
        <AppDropdown v-else :trigger="['click']" :disabled="humanizeDisabled">
          <AppButton size="small" :disabled="humanizeDisabled">
            <template #icon><Edit3 /></template>
            降AIGC
            <ChevronDown class="writer-score-action-caret" />
          </AppButton>
          <template #overlay>
            <AppMenu class="writer-score-reduce-menu" @click="emit('reduce', $event)">
              <AppMenuItem v-for="(item, index) in reduceTierOptions" :key="item.value || `reduce-tier-${index}`">
                {{ item.label }}
              </AppMenuItem>
            </AppMenu>
          </template>
        </AppDropdown>
      </div>
      <div class="writer-score-result-scroll">
        <p v-if="hasScore && scoreKicker" class="writer-score-note writer-score-source-note">{{ scoreKicker }}</p>
        <div class="quality-meter-track" :class="{ 'is-empty': !hasScore }">
          <div v-if="hasScore" class="quality-meter-fill"></div>
        </div>
        <div class="quality-meter-scale">
          <span>真人感强</span>
          <span>AI 味重</span>
        </div>
        <div class="section-ai-legend" :class="{ 'is-empty': !hasScore }">
          <div class="ai-distribution-row">
            <span class="ai-dist-human">人工特征 {{ hasDistribution ? distribution.human || 0 : "--" }}%</span>
            <span class="ai-dist-suspect">疑似 AI {{ hasDistribution ? distribution.suspect || 0 : "--" }}%</span>
            <span class="ai-dist-ai">AI 特征 {{ hasDistribution ? distribution.ai || 0 : "--" }}%</span>
          </div>
        </div>
        <template v-if="hasScore">
          <div v-if="humanizer?.labels?.length" class="quality-tag-grid">
            <AppTag v-for="label in humanizer.labels" :key="label" color="orange">{{ label }}</AppTag>
          </div>
          <div class="writer-score-detail-group">
            <p v-if="caption" class="writer-score-note writer-score-summary-note">{{ caption }}</p>
            <p v-if="humanizer?.summary && humanizer.summary !== caption" class="writer-score-note">
              {{ humanizer.summary }}
            </p>
            <p v-if="overlayEnabled" class="writer-score-note">
              预览区已按正文块叠加颜色：绿色偏真人，黄色疑似 AI，红色 AI 味高。
            </p>
            <p v-else-if="paragraphs.length" class="writer-score-note">
              默认先保持预览区干净。需要时点“AIGC标记”，就能看到哪些文字块偏 AI。
            </p>
            <p v-else class="writer-score-note">本次只返回总比例，没有返回可映射到正文的分段高亮。</p>
          </div>
        </template>
        <template v-else-if="postRefreshing || qualityStale">
          <p class="writer-score-note writer-score-summary-note">{{ caption }}</p>
        </template>
        <div v-else class="writer-score-empty-result">完成正文后点击“AIGC检测”查看结果。</div>
      </div>
    </div>
  </AppCard>
</template>

<style scoped src="../styles/WriterScoreCard.css"></style>
