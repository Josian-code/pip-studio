<script setup lang="ts">
import { ArrowLeft, ExternalLink, RefreshCw } from "lucide-vue-next";
import { AppAlert, AppButton, AppCard, AppDataTable, AppPagination, AppTag } from "@/shared/ui";
import { formatAdminTime, formatCount, labelOf } from "../model";
import { useAdminHotspotDetailRuntime } from "../model/runtime/useAdminHotspotDetailRuntime";

const {
  hotspotId,
  hotspot,
  sources,
  total,
  offset,
  limit,
  loading,
  error,
  columns,
  load,
  changePage,
  openSource,
  goBack,
} = useAdminHotspotDetailRuntime();
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar">
      <div>
        <AppButton type="link" size="small" :icon="ArrowLeft" @click="goBack">返回运行总览</AppButton>
        <h2>{{ hotspot?.title || `热点 ${hotspotId}` }}</h2>
        <p>归一化热点事实 · 来源分布和合并证据只读查看</p>
      </div>
      <AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton>
    </div>

    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />

    <div class="admin-detail-grid">
      <AppCard title="热点事实" :loading="loading">
        <dl class="admin-detail-list">
          <div><dt>热点 Key</dt><dd>{{ hotspot?.hotspotKey || "-" }}</dd></div>
          <div><dt>摘要</dt><dd>{{ hotspot?.summary || "-" }}</dd></div>
          <div><dt>热度分</dt><dd>{{ hotspot?.heatScore ?? "未知" }}</dd></div>
          <div><dt>趋势</dt><dd><AppTag color="blue">{{ labelOf(hotspot?.trendStatus) }}</AppTag></dd></div>
          <div><dt>首次 / 最近</dt><dd>{{ formatAdminTime(hotspot?.firstSeenTime) }} / {{ formatAdminTime(hotspot?.lastSeenTime) }}</dd></div>
        </dl>
      </AppCard>
      <AppCard title="覆盖与归一化" :loading="loading">
        <dl class="admin-detail-list">
          <div><dt>来源数</dt><dd>{{ formatCount(hotspot?.sourceCount) }}</dd></div>
          <div><dt>渠道覆盖</dt><dd>{{ formatCount(hotspot?.channelCoverageCount) }}</dd></div>
          <div><dt>平台覆盖</dt><dd>{{ formatCount(hotspot?.platformCoverageCount) }}</dd></div>
          <div><dt>展示状态</dt><dd>{{ labelOf(hotspot?.displayStatus) }}</dd></div>
          <div><dt>合并证据</dt><dd>{{ hotspot?.mergeEvidenceSummary || hotspot?.suppressionReason || "-" }}</dd></div>
        </dl>
      </AppCard>
    </div>

    <AppCard title="来源分布" :loading="loading">
      <AppDataTable :columns="columns" :rows="sources" row-key="itemId" empty-text="该热点没有来源条目">
        <template #cell-platformName="{ record }">{{ record.platformName || record.platformKey || "未归属平台" }}</template>
        <template #cell-channelName="{ record }">{{ record.channelName || record.channelKey || "未知渠道" }}</template>
        <template #cell-title="{ record }"><strong>{{ record.title || "未命名条目" }}</strong></template>
        <template #cell-currentRankNo="{ record }">{{ record.currentRankNo ?? "未记录" }}</template>
        <template #cell-currentRawHeatText="{ record }">{{ record.currentRawHeatText || record.currentRawHeatValue || "未记录" }}</template>
        <template #cell-heatScore="{ record }">{{ record.heatScore ?? "未知" }}</template>
        <template #cell-lastSeenTime="{ record }">{{ formatAdminTime(record.lastSeenTime) }}</template>
        <template #cell-sourceUrl="{ record }"><AppButton v-if="record.sourceUrl" type="link" size="small" :icon="ExternalLink" aria-label="查看原文" @click="openSource(record)">查看</AppButton><span v-else class="admin-muted">-</span></template>
      </AppDataTable>
      <AppPagination class="admin-pagination" :limit="limit" :offset="offset" :total="total" :loading="loading" @change="changePage" />
    </AppCard>
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-page-toolbar h2 { max-width: 760px; margin: 6px 0 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-detail-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px; }
.admin-detail-list { display: grid; gap: 0; margin: 0; }
.admin-detail-list div { display: flex; justify-content: space-between; gap: 18px; padding: 11px 0; border-bottom: 1px solid #eceef2; }
.admin-detail-list div:first-child { padding-top: 0; }
.admin-detail-list div:last-child { padding-bottom: 0; border-bottom: 0; }
.admin-detail-list dt { color: #7e838e; font-size: 13px; }
.admin-detail-list dd { max-width: 72%; margin: 0; color: #242831; font-size: 13px; text-align: right; }
.admin-pagination { margin-top: 14px; }
@media (max-width: 760px) { .admin-page-toolbar { display: block; } .admin-page-toolbar button { margin-top: 12px; } .admin-detail-grid { grid-template-columns: 1fr; } }
</style>
