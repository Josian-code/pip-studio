<script setup lang="ts">
import { onMounted, ref } from "vue";
import { RefreshCw } from "lucide-vue-next";
import { AppAlert, AppButton, AppCard, AppDataTable, AppTag, type AppDataTableColumn } from "@/shared/ui";
import { getAdminBatchPolicy, getAdminCatalogStatus, getAdminRetention, listAdminDependencies, listAdminProfiles, type AdminBatchPolicy, type AdminCatalogStatus, type AdminDependency, type AdminProfile, type AdminRetention } from "../api";
import { formatAdminTime, formatCount, labelOf } from "../model";

const dependencies = ref<AdminDependency[]>([]);
const retention = ref<AdminRetention[]>([]);
const profiles = ref<AdminProfile[]>([]);
const catalog = ref<AdminCatalogStatus | null>(null);
const batchPolicy = ref<AdminBatchPolicy | null>(null);
const loading = ref(true);
const error = ref("");
const dependencyColumns: AppDataTableColumn[] = [
  { key: "dependencyName", title: "依赖", minWidth: 170 },
  { key: "enabled", title: "开关", width: 80 },
  { key: "status", title: "状态", width: 110 },
  { key: "probe", title: "探针", width: 120 },
  { key: "affectedCapability", title: "影响能力", minWidth: 180 },
  { key: "fallbackCapability", title: "降级路径", minWidth: 180 },
  { key: "checkedTime", title: "检查时间", width: 160 },
];
const profileColumns: AppDataTableColumn[] = [
  { key: "configType", title: "配置类型", width: 130 },
  { key: "configVersion", title: "版本", width: 110 },
  { key: "status", title: "档案状态", width: 110 },
  { key: "runtimeStatus", title: "运行状态", width: 130 },
  { key: "title", title: "说明", minWidth: 230 },
  { key: "updateTime", title: "更新时间", width: 160 },
];

async function load() {
  loading.value = true;
  error.value = "";
  try {
    const [dependencyResult, retentionResult, profileResult, catalogResult, batchPolicyResult] = await Promise.all([
      listAdminDependencies(),
      getAdminRetention(),
      listAdminProfiles(),
      getAdminCatalogStatus(),
      getAdminBatchPolicy(),
    ]);
    dependencies.value = dependencyResult || [];
    retention.value = retentionResult || [];
    profiles.value = profileResult || [];
    catalog.value = catalogResult;
    batchPolicy.value = batchPolicyResult;
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : "系统配置加载失败";
  } finally {
    loading.value = false;
  }
}

onMounted(load);
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar"><div><h2>系统配置</h2><p>查看外部依赖、数据保留、策略档案和目录数据状态。策略发布能力按阶段开放。</p></div><AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton></div>
    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />

    <AppCard title="目录数据状态" :loading="loading">
      <div v-if="catalog" class="admin-catalog-grid"><div><span>平台</span><strong>{{ formatCount(catalog.platformCount) }}</strong></div><div><span>渠道</span><strong>{{ formatCount(catalog.channelCount) }}</strong></div><div><span>热榜渠道</span><strong>{{ formatCount(catalog.hotlistChannelCount) }}</strong></div><div><span>订阅渠道</span><strong>{{ formatCount(catalog.subscriptionChannelCount) }}</strong></div><div><span>双能力</span><strong>{{ formatCount(catalog.dualCapabilityChannelCount) }}</strong></div><div><span>参数模板</span><strong>{{ formatCount(catalog.templateChannelCount) }}</strong></div><div><span>工作区渠道</span><strong>{{ formatCount(catalog.workspaceChannelCount) }}</strong></div><div><span>数据时间</span><strong class="small-value">{{ formatAdminTime(catalog.asOfTime) }}</strong></div></div>
    </AppCard>

    <div class="admin-two-column">
      <AppCard title="运行依赖" :loading="loading"><AppDataTable :columns="dependencyColumns" :rows="dependencies" row-key="dependencyKey" empty-text="暂无依赖状态"><template #cell-dependencyName="{ record }"><strong>{{ record.dependencyName }}</strong><small class="admin-cell-subtitle">{{ record.dependencyKey }}</small></template><template #cell-enabled="{ record }"><AppTag :color="record.enabled ? 'green' : 'orange'">{{ record.enabled ? "已启用" : "已关闭" }}</AppTag></template><template #cell-status="{ record }"><AppTag :color="record.status === 'healthy' || record.status === 'ready' ? 'green' : record.status === 'unknown' ? 'blue' : 'orange'">{{ labelOf(record.status) }}</AppTag><small v-if="record.reasonCode" class="admin-cell-subtitle">{{ record.reasonCode }}</small></template><template #cell-probe="{ record }"><span>{{ record.probeType || "未探测" }}</span><small class="admin-cell-subtitle">{{ record.responseTimeMillis == null ? "耗时未知" : `${record.responseTimeMillis} ms` }}</small></template><template #cell-checkedTime="{ record }">{{ formatAdminTime(record.checkedTime) }}<small class="admin-cell-subtitle">有效至 {{ formatAdminTime(record.expiresTime) }}</small></template></AppDataTable></AppCard>
      <AppCard title="数据保留" :loading="loading"><div class="admin-retention-list"><div v-for="item in retention" :key="item.dataType" class="admin-retention-row"><div><strong>{{ item.dataType }}</strong><small>{{ item.source || "系统口径" }}</small><small>最近清理 {{ formatAdminTime(item.lastCleanupTime) }} · 下次计划 {{ formatAdminTime(item.nextCleanupTime) }}</small><small v-if="item.lastCleanupReason">{{ item.lastCleanupReason }}</small></div><div class="admin-retention-value"><strong>{{ item.retentionDays ?? "未知" }}</strong><span>天</span><small>受保护引用 {{ formatCount(item.protectedReferenceCount) }}</small><small>最近删除 {{ formatCount(item.lastCleanupDeletedCount) }}</small><AppTag :color="item.lastCleanupStatus === 'success' ? 'green' : item.lastCleanupStatus ? 'orange' : 'blue'">{{ item.lastCleanupStatus ? labelOf(item.lastCleanupStatus) : "执行未知" }}</AppTag></div></div><div v-if="!retention.length" class="admin-muted">暂无保留策略</div></div></AppCard>
    </div>

    <AppCard title="批量治理运行参数" :loading="loading">
      <div v-if="batchPolicy" class="admin-policy-grid">
        <div><span>配置版本</span><strong class="small-value">{{ batchPolicy.configVersion }}</strong></div>
        <div><span>单次目标上限</span><strong>{{ formatCount(batchPolicy.maxTargets) }}</strong></div>
        <div><span>预览有效期</span><strong>{{ batchPolicy.previewTtlSeconds }} 秒</strong></div>
        <div><span>分片大小</span><strong>{{ batchPolicy.chunkSize }}</strong></div>
        <div><span>最大并发</span><strong>{{ batchPolicy.maxConcurrency }}</strong></div>
        <div><span>单对象超时</span><strong>{{ batchPolicy.objectTimeoutSeconds }} 秒</strong></div>
        <div><span>任务超时</span><strong>{{ batchPolicy.jobTimeoutSeconds }} 秒</strong></div>
        <div><span>最大重试</span><strong>{{ batchPolicy.maxRetries }}</strong></div>
      </div>
      <div v-else class="admin-muted">暂无可确认的批量治理参数</div>
      <p v-if="batchPolicy" class="admin-policy-note">来源：{{ batchPolicy.source || "已发布系统配置" }} · 数据时间 {{ formatAdminTime(batchPolicy.asOfTime) }}</p>
    </AppCard>

    <AppCard title="策略档案" :loading="loading"><AppDataTable :columns="profileColumns" :rows="profiles" row-key="profileId" empty-text="暂无策略档案"><template #cell-configType="{ record }">{{ record.configType }}</template><template #cell-status="{ record }"><AppTag :color="record.status === 'published' ? 'green' : record.status === 'draft' ? 'blue' : 'orange'">{{ labelOf(record.status) }}</AppTag></template><template #cell-runtimeStatus="{ record }">{{ labelOf(record.runtimeStatus) }}<small v-if="record.runtimeStatusReason" class="admin-cell-subtitle">{{ record.runtimeStatusReason }}</small></template><template #cell-title="{ record }">{{ record.title || record.summary || "未提供说明" }}</template><template #cell-updateTime="{ record }">{{ formatAdminTime(record.updateTime) }}</template></AppDataTable></AppCard>
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-page-toolbar h2 { margin: 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-catalog-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; }
.admin-catalog-grid > div { min-height: 74px; padding: 14px; border: 1px solid #e7e9ee; border-radius: 8px; background: #fafbfc; }
.admin-catalog-grid span, .admin-catalog-grid strong { display: block; }
.admin-catalog-grid span { color: #7e838e; font-size: 12px; }
.admin-catalog-grid strong { margin-top: 8px; color: #242831; font-size: 21px; line-height: 24px; }
.admin-catalog-grid .small-value { font-size: 13px; }
.admin-two-column { display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(300px, 0.75fr); gap: 20px; }
.admin-cell-subtitle { display: block; margin-top: 3px; color: #8b909b; font-size: 12px; }
.admin-retention-list { display: grid; gap: 0; }
.admin-retention-row { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 14px 0; border-bottom: 1px solid #eceef2; }
.admin-retention-row:first-child { padding-top: 0; }
.admin-retention-row:last-child { padding-bottom: 0; border-bottom: 0; }
.admin-retention-row strong, .admin-retention-row small { display: block; }
.admin-retention-row small { margin-top: 4px; color: #858a94; font-size: 12px; }
.admin-retention-value { min-width: 100px; text-align: right; }
.admin-retention-value strong { display: inline; font-size: 22px; }
.admin-retention-value span { margin-left: 3px; color: #7c818b; font-size: 12px; }
.admin-retention-value :deep(.app-tag) { margin-top: 6px; }
.admin-policy-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; }
.admin-policy-grid > div { min-height: 68px; padding: 12px 14px; border: 1px solid #e7e9ee; border-radius: 8px; background: #fafbfc; }
.admin-policy-grid span, .admin-policy-grid strong { display: block; }
.admin-policy-grid span { color: #7e838e; font-size: 12px; }
.admin-policy-grid strong { margin-top: 7px; color: #242831; font-size: 17px; }
.admin-policy-note { margin: 12px 0 0; color: #858a94; font-size: 12px; }
.admin-muted { color: #858a94; font-size: 13px; }
@media (max-width: 1000px) { .admin-catalog-grid, .admin-policy-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } .admin-two-column { grid-template-columns: 1fr; } }
@media (max-width: 600px) { .admin-page-toolbar { display: block; } .admin-page-toolbar button { margin-top: 12px; } .admin-catalog-grid, .admin-policy-grid { grid-template-columns: 1fr; } }
</style>
