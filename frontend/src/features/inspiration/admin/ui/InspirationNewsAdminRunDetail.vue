<script setup lang="ts">
import { computed, onMounted, ref } from "vue";
import { ArrowLeft, ExternalLink, RefreshCw } from "lucide-vue-next";
import { useRoute, useRouter } from "vue-router";
import { AppAlert, AppButton, AppCard, AppDataTable, AppPagination, AppTag, type AppDataTableColumn } from "@/shared/ui";
import {
  getAdminRun,
  getAdminRunEvidence,
  listAdminRunItems,
  type AdminRun,
  type AdminRunEvidence,
  type AdminRunItem,
} from "../api";
import { formatAdminTime, formatCount, labelOf } from "../model";

const route = useRoute();
const router = useRouter();
const recordId = computed(() => String(route.params["recordId"] || ""));
const run = ref<AdminRun | null>(null);
const evidence = ref<AdminRunEvidence | null>(null);
const observations = ref<AdminRunItem[]>([]);
const total = ref(0);
const offset = ref(0);
const limit = 30;
const loading = ref(true);
const error = ref("");

const columns: AppDataTableColumn[] = [
  { key: "itemTitle", title: "条目", minWidth: 280 },
  { key: "capturedTime", title: "采集时间", width: 160 },
  { key: "hitInRecord", title: "本批次", width: 90 },
  { key: "rankNo", title: "原始排名", width: 90, align: "right" },
  { key: "heatRankNo", title: "热度排名", width: 90, align: "right" },
  { key: "heatScore", title: "热度分", width: 90, align: "right" },
  { key: "observationStatus", title: "状态", width: 110 },
  { key: "action", title: "下钻", width: 80, align: "right" },
];

async function load() {
  loading.value = true;
  error.value = "";
  try {
    const [runResult, itemResult, evidenceResult] = await Promise.all([
      getAdminRun(recordId.value),
      listAdminRunItems(recordId.value, { limit, offset: offset.value }),
      getAdminRunEvidence(recordId.value),
    ]);
    run.value = runResult;
    observations.value = itemResult.records || [];
    total.value = itemResult.totalCount || 0;
    evidence.value = evidenceResult;
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : "采集记录详情加载失败";
  } finally {
    loading.value = false;
  }
}

function goBack() {
  if (run.value?.channelId) {
    void router.push(`/admin/inspiration/news/channels/${run.value.channelId}`);
    return;
  }
  void router.push("/admin/inspiration/news/overview");
}

function changePage(nextOffset: number) {
  offset.value = nextOffset;
  void load();
}

function statusColor(status: unknown) {
  const value = String(status || "");
  return value === "succeeded" || value === "partial_failed" ? "green" : value === "failed" || value === "timeout" ? "red" : "orange";
}

function openHotspot(item: AdminRunItem) {
  if (item.hotspotItemId) {
    void router.push(`/admin/inspiration/news/hotspots/${item.hotspotItemId}`);
  }
}
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar">
      <div>
        <AppButton type="link" size="small" :icon="ArrowLeft" @click="goBack">返回来源</AppButton>
        <h2>采集记录详情</h2>
        <p>{{ run?.channelName || run?.channelKey || `记录 ${recordId}` }} · 只读运行事实和批次观测</p>
      </div>
      <AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton>
    </div>

    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />

    <div class="admin-detail-grid">
      <AppCard title="运行摘要" :loading="loading">
        <dl class="admin-detail-list">
          <div><dt>渠道</dt><dd>{{ run?.channelName || run?.channelKey || "-" }}</dd></div>
          <div><dt>平台</dt><dd>{{ run?.platformName || run?.platformKey || "未归属平台" }}</dd></div>
          <div><dt>触发方式</dt><dd>{{ labelOf(run?.triggerType) }}</dd></div>
          <div><dt>采集模式</dt><dd>{{ labelOf(run?.collectMode) }}</dd></div>
          <div><dt>结果</dt><dd><AppTag :color="statusColor(run?.status)">{{ labelOf(run?.status) }}</AppTag></dd></div>
          <div><dt>权威快照</dt><dd>{{ run?.snapshotAuthoritative ? "是" : "否" }}</dd></div>
        </dl>
      </AppCard>
      <AppCard title="数量与质量" :loading="loading">
        <dl class="admin-detail-list">
          <div><dt>开始 / 完成</dt><dd>{{ formatAdminTime(run?.startedTime) }} / {{ formatAdminTime(run?.finishedTime) }}</dd></div>
          <div><dt>耗时</dt><dd>{{ run?.latencyMillis == null ? "未知" : `${formatCount(run.latencyMillis)} ms` }}</dd></div>
          <div><dt>抓取 / 有效</dt><dd>{{ formatCount(run?.fetchedCount) }} / {{ formatCount(run?.validCount) }}</dd></div>
          <div><dt>新增 / 更新 / 未变</dt><dd>{{ formatCount(run?.insertedCount) }} / {{ formatCount(run?.updatedCount) }} / {{ formatCount(run?.unchangedCount) }}</dd></div>
          <div><dt>归一化 / 观测</dt><dd>{{ formatCount(run?.normalizedCount) }} / {{ formatCount(run?.observationCount) }}</dd></div>
          <div><dt>质量</dt><dd>{{ run?.qualityScore ?? "未知" }} · {{ labelOf(run?.qualityLevel) }}</dd></div>
        </dl>
      </AppCard>
    </div>

    <AppCard title="失败证据" :loading="loading">
      <dl class="admin-detail-list evidence-list">
        <div><dt>状态</dt><dd>{{ evidence?.available ? "可查看" : "不可用" }}</dd></div>
        <div><dt>类型 / 大小</dt><dd>{{ evidence?.contentType || "-" }} / {{ evidence?.sizeBytes == null ? "未知" : `${formatCount(evidence.sizeBytes)} bytes` }}</dd></div>
        <div><dt>保留到</dt><dd>{{ formatAdminTime(evidence?.expiresTime) }}</dd></div>
        <div><dt>诊断</dt><dd>{{ evidence?.diagnosticSummary || evidence?.unavailableReasonCode || "无" }}</dd></div>
      </dl>
    </AppCard>

    <AppCard title="本批次观测条目" :loading="loading">
      <AppDataTable :columns="columns" :rows="observations" row-key="observationId" empty-text="该采集批次没有观测条目">
        <template #cell-itemTitle="{ record }"><strong>{{ record.itemTitle || "未命名条目" }}</strong><small class="admin-cell-subtitle">{{ record.observationReason || record.heatSource || "" }}</small></template>
        <template #cell-capturedTime="{ record }">{{ formatAdminTime(record.capturedTime) }}</template>
        <template #cell-hitInRecord="{ record }">{{ record.hitInRecord ? "命中" : "未命中" }}</template>
        <template #cell-rankNo="{ record }">{{ record.rankNo ?? "未记录" }}</template>
        <template #cell-heatRankNo="{ record }">{{ record.heatRankNo ?? "未记录" }}</template>
        <template #cell-heatScore="{ record }">{{ record.heatScore ?? "未知" }}</template>
        <template #cell-observationStatus="{ record }"><AppTag :color="record.observationStatus === 'present' ? 'green' : 'orange'">{{ labelOf(record.observationStatus) }}</AppTag></template>
        <template #cell-action="{ record }"><AppButton v-if="record.hotspotItemId" type="link" size="small" :icon="ExternalLink" aria-label="查看归一化热点" @click="openHotspot(record)">热点</AppButton><span v-else class="admin-muted">-</span></template>
      </AppDataTable>
      <AppPagination class="admin-pagination" :limit="limit" :offset="offset" :total="total" :loading="loading" @change="changePage" />
    </AppCard>
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-page-toolbar h2 { margin: 6px 0 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-detail-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px; }
.admin-detail-list { display: grid; gap: 0; margin: 0; }
.admin-detail-list div { display: flex; justify-content: space-between; gap: 18px; padding: 11px 0; border-bottom: 1px solid #eceef2; }
.admin-detail-list div:first-child { padding-top: 0; }
.admin-detail-list div:last-child { padding-bottom: 0; border-bottom: 0; }
.admin-detail-list dt { color: #7e838e; font-size: 13px; }
.admin-detail-list dd { max-width: 72%; margin: 0; color: #242831; font-size: 13px; text-align: right; }
.admin-cell-subtitle { display: block; margin-top: 3px; color: #8b909b; font-size: 12px; }
.admin-pagination { margin-top: 14px; }
@media (max-width: 760px) { .admin-page-toolbar { display: block; } .admin-page-toolbar button { margin-top: 12px; } .admin-detail-grid { grid-template-columns: 1fr; } }
</style>
