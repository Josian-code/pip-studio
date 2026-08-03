<script setup lang="ts">
import { computed, onMounted, ref, watch } from "vue";
import { Pencil, Plus, RefreshCw, Search } from "lucide-vue-next";
import { useRoute, useRouter } from "vue-router";
import { AppAlert, AppButton, AppCard, AppDataTable, AppInput, AppPagination, AppSelect, AppTag, type AppDataTableColumn } from "@/shared/ui";
import {
  createAdminPlatform,
  listAdminPlatforms,
  previewAdminPlatformChange,
  updateAdminPlatform,
  type AdminChangePreview,
  type AdminPlatform,
  type AdminPlatformCreatePayload,
  type AdminPlatformUpdatePayload,
} from "../api";
import { formatAdminTime, formatCount, labelOf } from "../model";
import InspirationNewsAdminChangePreview from "./InspirationNewsAdminChangePreview.vue";
import InspirationNewsAdminPlatformEditor from "./InspirationNewsAdminPlatformEditor.vue";

const route = useRoute();
const router = useRouter();
const rows = ref<AdminPlatform[]>([]);
const total = ref(0);
const loading = ref(false);
const error = ref("");
const editorOpen = ref(false);
const editorError = ref("");
const editorLoading = ref(false);
const editorPlatform = ref<AdminPlatform | null>(null);
const previewOpen = ref(false);
const previewLoading = ref(false);
const previewError = ref("");
const preview = ref<AdminChangePreview | null>(null);
const pendingPayload = ref<AdminPlatformUpdatePayload | null>(null);
const keyword = ref(String(route.query["keyword"] || ""));
const status = ref(String(route.query["status"] || ""));
const region = ref(String(route.query["region"] || ""));
const collectMode = ref(String(route.query["collectMode"] || ""));
const platformType = ref(String(route.query["platformType"] || ""));
const capabilityFilter = ref(String(route.query["capability"] || ""));
const sourceScope = ref(String(route.query["sourceScope"] || ""));
const catalogVisibility = ref(String(route.query["catalogVisibility"] || ""));
const issueStatus = ref(String(route.query["issueStatus"] || ""));
const logoStatus = ref(String(route.query["logoStatus"] || ""));
const limit = ref(Number(route.query["limit"] || 30));
const offset = ref(Number(route.query["offset"] || 0));
let requestId = 0;

const columns: AppDataTableColumn[] = [
  { key: "platformName", title: "平台", minWidth: 190 },
  { key: "lifecycleStatus", title: "生命周期", width: 110 },
  { key: "channelCount", title: "渠道", width: 80, align: "right" },
  { key: "availableHotlistChannelCount", title: "可用热榜", width: 100, align: "right" },
  { key: "availableSubscriptionChannelCount", title: "可用订阅", width: 100, align: "right" },
  { key: "logoStatus", title: "Logo", width: 110 },
  { key: "healthStatus", title: "健康", width: 100 },
  { key: "lastSuccessTime", title: "最近成功", width: 160 },
  { key: "action", title: "操作", width: 150, align: "right" },
];

const statusOptions = [
  { label: "全部生命周期", value: "" },
  { label: "正常", value: "active" },
  { label: "已暂停", value: "paused" },
  { label: "受限", value: "restricted" },
  { label: "已停用", value: "disabled" },
];
const regionOptions = [
  { label: "全部区域", value: "" },
  { label: "国内", value: "domestic" },
  { label: "国际", value: "international" },
  { label: "全球", value: "global" },
];
const modeOptions = [
  { label: "全部采集模式", value: "" },
  { label: "RSS", value: "rss" },
  { label: "JSON", value: "json" },
  { label: "HTML", value: "html" },
  { label: "Adapter", value: "adapter" },
];
const platformTypeOptions = [
  { label: "全部平台类型", value: "" },
  { label: "社交", value: "social" },
  { label: "媒体", value: "media" },
  { label: "搜索", value: "search" },
  { label: "社区", value: "community" },
  { label: "博客", value: "blog" },
  { label: "组织", value: "organization" },
  { label: "其他", value: "other" },
];
const capabilityOptions = [
  { label: "全部能力", value: "" },
  { label: "仅热榜", value: "hotlist" },
  { label: "仅订阅", value: "subscription" },
  { label: "双能力", value: "dual" },
];
const sourceScopeOptions = [
  { label: "全部来源作用域", value: "" },
  { label: "System", value: "system" },
  { label: "Workspace", value: "workspace" },
  { label: "用户来源", value: "user" },
];
const catalogVisibilityOptions = [
  { label: "全部目录状态", value: "" },
  { label: "目录可见", value: "visible" },
  { label: "目录隐藏", value: "hidden" },
];
const issueStatusOptions = [
  { label: "全部异常状态", value: "" },
  { label: "存在异常", value: "abnormal" },
  { label: "无异常", value: "normal" },
];
const logoStatusOptions = [
  { label: "全部 Logo 状态", value: "" },
  { label: "品牌 Logo", value: "brand_logo" },
  { label: "占位图", value: "placeholder_logo" },
  { label: "缺少 Logo", value: "missing_logo" },
  { label: "Logo 不可用", value: "unavailable_logo" },
];
const logoStatusLabels: Record<string, string> = {
  brand_logo: "品牌 Logo",
  placeholder_logo: "占位图",
  missing_logo: "缺失",
  unavailable_logo: "不可用",
};
const pageSizes = [30, 50, 100].map((value) => ({ label: `${value} 条/页`, value }));

const hasFilters = computed(() => Boolean(keyword.value || status.value || region.value || collectMode.value || platformType.value || capabilityFilter.value || sourceScope.value || catalogVisibility.value || issueStatus.value || logoStatus.value));

function updateUrl(nextOffset = 0) {
  void router.replace({
    query: {
      ...(keyword.value ? { keyword: keyword.value } : {}),
      ...(status.value ? { status: status.value } : {}),
      ...(region.value ? { region: region.value } : {}),
      ...(collectMode.value ? { collectMode: collectMode.value } : {}),
      ...(platformType.value ? { platformType: platformType.value } : {}),
      ...(capabilityFilter.value ? { capability: capabilityFilter.value } : {}),
      ...(sourceScope.value ? { sourceScope: sourceScope.value } : {}),
      ...(catalogVisibility.value ? { catalogVisibility: catalogVisibility.value } : {}),
      ...(issueStatus.value ? { issueStatus: issueStatus.value } : {}),
      ...(logoStatus.value ? { logoStatus: logoStatus.value } : {}),
      limit: String(limit.value),
      ...(nextOffset ? { offset: String(nextOffset) } : {}),
    },
  });
}

async function load() {
  const currentRequestId = ++requestId;
  loading.value = true;
  error.value = "";
  try {
    const page = await listAdminPlatforms({
      keyword: keyword.value.trim(),
      status: status.value,
      region: region.value,
      collectMode: collectMode.value,
      platformType: platformType.value,
      capability: capabilityFilter.value,
      sourceScope: sourceScope.value,
      catalogVisibility: catalogVisibility.value,
      issueStatus: issueStatus.value,
      logoStatus: logoStatus.value,
      limit: limit.value,
      offset: offset.value,
    });
    if (currentRequestId !== requestId) return;
    rows.value = page.records || [];
    total.value = page.totalCount || 0;
  } catch (reason) {
    if (currentRequestId !== requestId) return;
    error.value = reason instanceof Error ? reason.message : "平台列表加载失败";
  } finally {
    if (currentRequestId === requestId) loading.value = false;
  }
}

function search() {
  offset.value = 0;
  updateUrl();
  void load();
}

function changePage(nextOffset: number) {
  offset.value = nextOffset;
  updateUrl(nextOffset);
  void load();
}

function changeLimit(value: unknown) {
  limit.value = Number(value) || 30;
  search();
}

function openPlatform(platform: AdminPlatform) {
  void router.push({ path: `/admin/inspiration/news/platforms/${encodeURIComponent(platform.platformKey)}`, query: route.query });
}

function openCreate() {
  editorPlatform.value = null;
  editorError.value = "";
  editorOpen.value = true;
}

function openEdit(platform: AdminPlatform) {
  editorPlatform.value = platform;
  editorError.value = "";
  editorOpen.value = true;
}

function closeEditor() {
  if (editorLoading.value) return;
  editorOpen.value = false;
}

async function submitPlatform(payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload) {
  editorError.value = "";
  editorLoading.value = true;
  try {
    if (!editorPlatform.value) {
      await createAdminPlatform(payload as AdminPlatformCreatePayload);
      editorOpen.value = false;
      await load();
      return;
    }
    const updatePayload = payload as AdminPlatformUpdatePayload;
    pendingPayload.value = updatePayload;
    previewError.value = "";
    previewLoading.value = true;
    previewOpen.value = true;
    preview.value = await previewAdminPlatformChange(updatePayload);
  } catch (reason) {
    const message = reason instanceof Error ? reason.message : "平台操作失败";
    if (previewOpen.value) previewError.value = message;
    else editorError.value = message;
  } finally {
    editorLoading.value = false;
    previewLoading.value = false;
  }
}

function cancelPreview() {
  if (previewLoading.value) return;
  previewOpen.value = false;
  preview.value = null;
  pendingPayload.value = null;
}

async function confirmPreview() {
  if (!preview.value || !pendingPayload.value) return;
  previewLoading.value = true;
  previewError.value = "";
  try {
    await updateAdminPlatform({ ...pendingPayload.value, previewToken: preview.value.previewToken });
    cancelPreview();
    editorOpen.value = false;
    await load();
  } catch (reason) {
    previewError.value = reason instanceof Error ? reason.message : "平台更新失败";
  } finally {
    previewLoading.value = false;
  }
}

watch(
  () => route.query,
  (query) => {
    keyword.value = String(query["keyword"] || "");
    status.value = String(query["status"] || "");
    region.value = String(query["region"] || "");
    collectMode.value = String(query["collectMode"] || "");
    platformType.value = String(query["platformType"] || "");
    capabilityFilter.value = String(query["capability"] || "");
    sourceScope.value = String(query["sourceScope"] || "");
    catalogVisibility.value = String(query["catalogVisibility"] || "");
    issueStatus.value = String(query["issueStatus"] || "");
    logoStatus.value = String(query["logoStatus"] || "");
    limit.value = Number(query["limit"] || 30);
    offset.value = Number(query["offset"] || 0);
  },
);

onMounted(load);
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar">
      <div><h2>平台管理</h2><p>平台是用户入口，业务能力和运行状态由所属渠道聚合。</p></div>
      <div class="admin-toolbar-actions"><AppButton :icon="Plus" type="primary" @click="openCreate">新增平台</AppButton><AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton></div>
    </div>
    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />

    <AppCard class="admin-filter-card">
      <div class="admin-filter-grid">
        <AppInput v-model:value="keyword" placeholder="搜索平台名称、Key" @keyup.enter="search"><template #prefix><Search class="size-4 text-studio-faint" /></template></AppInput>
        <AppSelect :value="status" :options="statusOptions" @update:value="status = String($event || '')" />
        <AppSelect :value="region" :options="regionOptions" @update:value="region = String($event || '')" />
        <AppSelect :value="collectMode" :options="modeOptions" @update:value="collectMode = String($event || '')" />
        <AppSelect :value="platformType" :options="platformTypeOptions" @update:value="platformType = String($event || '')" />
        <AppSelect :value="capabilityFilter" :options="capabilityOptions" @update:value="capabilityFilter = String($event || '')" />
        <AppSelect :value="sourceScope" :options="sourceScopeOptions" @update:value="sourceScope = String($event || '')" />
        <AppSelect :value="catalogVisibility" :options="catalogVisibilityOptions" @update:value="catalogVisibility = String($event || '')" />
        <AppSelect :value="issueStatus" :options="issueStatusOptions" @update:value="issueStatus = String($event || '')" />
        <AppSelect :value="logoStatus" :options="logoStatusOptions" @update:value="logoStatus = String($event || '')" />
        <AppButton type="primary" @click="search">查询</AppButton>
        <AppButton v-if="hasFilters" @click="keyword = ''; status = ''; region = ''; collectMode = ''; platformType = ''; capabilityFilter = ''; sourceScope = ''; catalogVisibility = ''; issueStatus = ''; logoStatus = ''; search()">清空筛选</AppButton>
      </div>
    </AppCard>

    <AppCard :loading="loading">
      <AppDataTable :columns="columns" :rows="rows" row-key="platformId" empty-text="当前筛选没有平台">
        <template #cell-platformName="{ record }"><button class="admin-link-button" @click="openPlatform(record)"><strong>{{ record.platformName }}</strong><small>{{ record.platformKey }} · {{ record.region || "未设置区域" }}</small></button></template>
        <template #cell-lifecycleStatus="{ record }"><AppTag :color="record.lifecycleStatus === 'active' ? 'green' : record.lifecycleStatus === 'disabled' ? 'red' : 'orange'">{{ labelOf(record.lifecycleStatus) }}</AppTag></template>
        <template #cell-channelCount="{ record }">{{ formatCount(record.channelCount) }}</template>
        <template #cell-availableHotlistChannelCount="{ record }">{{ formatCount(record.availableHotlistChannelCount) }}</template>
        <template #cell-availableSubscriptionChannelCount="{ record }">{{ formatCount(record.availableSubscriptionChannelCount) }}</template>
        <template #cell-logoStatus="{ record }"><AppTag :color="record.logoStatus === 'brand_logo' ? 'green' : record.logoStatus === 'missing_logo' ? 'red' : 'orange'">{{ logoStatusLabels[record.logoStatus || ''] || "未知" }}</AppTag></template>
        <template #cell-healthStatus="{ record }"><AppTag :color="record.healthStatus === 'healthy' ? 'green' : record.healthStatus === 'unknown' ? 'blue' : 'orange'">{{ labelOf(record.healthStatus) }}</AppTag></template>
        <template #cell-lastSuccessTime="{ record }">{{ formatAdminTime(record.lastSuccessTime) }}</template>
        <template #cell-action="{ record }"><div class="admin-row-actions"><AppButton type="link" size="small" :icon="Pencil" @click="openEdit(record)">编辑</AppButton><AppButton type="link" size="small" @click="openPlatform(record)">详情</AppButton></div></template>
      </AppDataTable>
      <div class="admin-list-footer"><AppSelect :value="limit" :options="pageSizes" size="small" @update:value="changeLimit" /><AppPagination :limit="limit" :offset="offset" :total="total" :loading="loading" @change="changePage" /></div>
    </AppCard>

    <InspirationNewsAdminPlatformEditor
      :open="editorOpen"
      :platform="editorPlatform"
      :loading="editorLoading"
      :error="editorError"
      @update:open="editorOpen = $event"
      @submit="submitPlatform"
    />
    <InspirationNewsAdminChangePreview
      :open="previewOpen"
      :preview="preview"
      :error="previewError"
      :confirm-loading="previewLoading"
      title="确认平台变更"
      @update:open="previewOpen = $event"
      @cancel="cancelPreview"
      @confirm="confirmPreview"
    />
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-toolbar-actions, .admin-row-actions { display: inline-flex; align-items: center; gap: 10px; }
.admin-page-toolbar h2 { margin: 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-filter-card { padding: 14px 16px; }
.admin-filter-grid { display: grid; grid-template-columns: minmax(220px, 1.4fr) repeat(4, minmax(140px, 0.75fr)) auto auto; gap: 10px; align-items: center; }
.admin-link-button { display: grid; gap: 3px; padding: 0; border: 0; background: transparent; color: #2563eb; text-align: left; cursor: pointer; }
.admin-link-button small { color: #8b909b; font-size: 12px; }
.admin-list-footer { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding-top: 14px; }
@media (max-width: 1100px) { .admin-filter-grid { grid-template-columns: repeat(3, minmax(150px, 1fr)); } }
@media (max-width: 720px) { .admin-page-toolbar { display: block; } .admin-toolbar-actions { margin-top: 12px; } .admin-filter-grid { grid-template-columns: 1fr; } .admin-list-footer { align-items: stretch; flex-direction: column; } }
</style>
