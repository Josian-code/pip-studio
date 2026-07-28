<script setup lang="ts">
import type { TemplateStats } from "../types";

interface TemplateStatsPanelProps {
  stats?: TemplateStats | undefined;
  systemTemplateCount?: number | undefined;
  totalTemplateCount?: number | undefined;
}

withDefaults(defineProps<TemplateStatsPanelProps>(), {
  stats: () => ({}),
  systemTemplateCount: 0,
  totalTemplateCount: 0,
});
</script>

<template>
  <section class="template-stats">
    <article class="stat-card">
      <span>模板总数</span>
      <strong>{{ totalTemplateCount }}</strong>
    </article>
    <article class="stat-card">
      <span>系统模板</span>
      <strong>{{ systemTemplateCount }}</strong>
    </article>
    <article class="stat-card">
      <span>我的模板</span>
      <strong>{{ stats.learnedStyleCount || 0 }}</strong>
    </article>
    <article class="stat-card">
      <span>模板分类</span>
      <strong>{{ 1 + (stats.articleTemplateCategoryCount || 0) }}</strong>
    </article>
    <article class="stat-card">
      <span>组件包</span>
      <strong>{{ stats.templateAssetPackCount || 0 }}</strong>
    </article>
  </section>
</template>

<style scoped src="../styles/TemplateStatsPanel.css"></style>
