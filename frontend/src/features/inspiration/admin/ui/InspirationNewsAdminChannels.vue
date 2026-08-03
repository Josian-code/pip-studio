<script setup lang="ts">
import { computed, onMounted, ref, watch } from "vue";
import { Layers3, Pencil, Plus, RefreshCw, Search } from "lucide-vue-next";
import { useRoute, useRouter } from "vue-router";
import { AppAlert, AppButton, AppCard, AppDataTable, AppInput, AppModal, AppPagination, AppSelect, AppTag, AppTextarea, type AppDataTableColumn } from "@/shared/ui";
import {
  createAdminChannel,
  listAdminChannels,
  previewAdminBatch,
  previewAdminChannelChange,
  submitAdminBatch,
  updateAdminChannel,
  type AdminBatchAction,
  type AdminBatchPreview,
  type AdminChangePreview,
  type AdminChannel,
  type AdminChannelCreatePayload,
  type AdminChannelUpdatePayload,
} from "../api";
import { formatAdminTime, formatCount, labelOf } from "../model";
import InspirationNewsAdminChangePreview from "./InspirationNewsAdminChangePreview.vue";
import InspirationNewsAdminChannelEditor from "./InspirationNewsAdminChannelEditor.vue";
import InspirationNewsAdminPlatformPicker from "./InspirationNewsAdminPlatformPicker.vue";

const route = useRoute();
const router = useRouter();
const rows = ref<AdminChannel[]>([]);
const total = ref(0);
const loading = ref(false);
const error = ref("");
const editorOpen = ref(false);
const editorError = ref("");
const editorLoading = ref(false);
const editorChannel = ref<AdminChannel | null>(null);
const previewOpen = ref(false);
const previewLoading = ref(false);
const previewError = ref("");
const preview = ref<AdminChangePreview | null>(null);
const pendingPayload = ref<AdminChannelUpdatePayload | null>(null);
const selectedChannelIds = ref<string[]>([]);
const selectionMode = ref<"page" | "filter">("page");
const batchOpen = ref(false);
const batchStage = ref<"form" | "preview">("form");
const batchAction = ref<AdminBatchAction>("set_catalog_visible");
const batchCatalog = ref<"hotlist" | "subscription" | "both">("both");
const batchVisible = ref(true);
const batchFollowable = ref(true);
const batchPlatformId = ref<number | null>(null);
const batchHotlistEnabled = ref(true);
const batchSubscriptionEnabled = ref(true);
const batchReason = ref("");
const batchLoading = ref(false);
const batchError = ref("");
const batchPreview = ref<AdminBatchPreview | null>(null);
const batchJobId = ref<number | null>(null);
const batchNotice = ref("");
const keyword = ref(String(route.query["keyword"] || ""));
const platformKey = ref(String(route.query["platformKey"] || ""));
const status = ref(String(route.query["status"] || ""));
const collectMode = ref(String(route.query["collectMode"] || ""));
const capabilityFilter = ref(String(route.query["capability"] || ""));
const sourceScope = ref(String(route.query["sourceScope"] || ""));
const entryType = ref(String(route.query["entryType"] || ""));
const inspirationType = ref(String(route.query["inspirationType"] || ""));
const catalogVisibility = ref(String(route.query["catalogVisibility"] || ""));
const followable = ref(String(route.query["followable"] || ""));
const configStatus = ref(String(route.query["configStatus"] || ""));
const complianceStatus = ref(String(route.query["complianceStatus"] || ""));
const manualRequired = ref(String(route.query["manualRequired"] || ""));
const issueStatus = ref(String(route.query["issueStatus"] || ""));
const limit = ref(Number(route.query["limit"] || 30));
const offset = ref(Number(route.query["offset"] || 0));
let requestId = 0;

const columns: AppDataTableColumn[] = [
  { key: "channelName", title: "渠道", minWidth: 220 },
  { key: "platformName", title: "平台", minWidth: 140 },
  { key: "capability", title: "能力", width: 120 },
  { key: "collectMode", title: "采集", width: 90 },
  { key: "lifecycleStatus", title: "生命周期", width: 110 },
  { key: "collectable", title: "执行", width: 90 },
  { key: "lastSuccessTime", title: "最近成功", width: 160 },
  { key: "action", title: "操作", width: 150, align: "right" },
];
const statusOptions = [
  { label: "全部生命周期", value: "" },
  { label: "候选", value: "candidate" },
  { label: "正常", value: "active" },
  { label: "已暂停", value: "paused" },
  { label: "受限", value: "restricted" },
  { label: "已停用", value: "disabled" },
];
const modeOptions = [
  { label: "全部采集模式", value: "" },
  { label: "RSS", value: "rss" },
  { label: "JSON", value: "json" },
  { label: "HTML", value: "html" },
  { label: "Adapter", value: "adapter" },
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
const entryTypeOptions = [
  { label: "全部入口类型", value: "" },
  { label: "可执行渠道", value: "executable_channel" },
  { label: "RSS 路由模板", value: "route_template" },
  { label: "Bridge 模板", value: "bridge_template" },
  { label: "账号模板", value: "account_template" },
];
const inspirationTypeOptions = [
  { label: "全部灵感类型", value: "" },
  { label: "文章", value: "article" },
  { label: "社交媒体", value: "social" },
  { label: "图片", value: "image" },
  { label: "音频", value: "audio" },
  { label: "视频", value: "video" },
];
const catalogVisibilityOptions = [
  { label: "全部目录状态", value: "" },
  { label: "任一目录可见", value: "visible" },
  { label: "两个目录隐藏", value: "hidden" },
  { label: "热榜目录可见", value: "hotlist_visible" },
  { label: "订阅目录可见", value: "subscription_visible" },
];
const yesNoOptions = [
  { label: "不筛选", value: "" },
  { label: "是", value: "true" },
  { label: "否", value: "false" },
];
const configStatusOptions = [
  { label: "全部配置状态", value: "" },
  { label: "就绪", value: "ready" },
  { label: "未完成", value: "incomplete" },
  { label: "无效", value: "invalid" },
];
const complianceStatusOptions = [
  { label: "全部合规状态", value: "" },
  { label: "允许", value: "allowed" },
  { label: "审核中", value: "review" },
  { label: "阻断", value: "blocked" },
];
const issueStatusOptions = [
  { label: "全部异常状态", value: "" },
  { label: "存在异常", value: "abnormal" },
  { label: "无异常", value: "normal" },
];
const pageSizes = [30, 50, 100].map((value) => ({ label: `${value} 条/页`, value }));
const hasFilters = computed(() => Boolean(keyword.value || platformKey.value || status.value || collectMode.value || capabilityFilter.value || sourceScope.value || entryType.value || inspirationType.value || catalogVisibility.value || followable.value || configStatus.value || complianceStatus.value || manualRequired.value || issueStatus.value));
const batchActionOptions = [
  { label: "设置目录展示", value: "set_catalog_visible" },
  { label: "设置可关注", value: "set_followable" },
  { label: "暂停采集", value: "pause_collect" },
  { label: "恢复采集", value: "resume_collect" },
  { label: "变更所属平台", value: "change_platform" },
  { label: "变更渠道能力", value: "change_capability" },
] satisfies Array<{ label: string; value: AdminBatchAction }>;
const catalogOptions = [
  { label: "热榜和订阅目录", value: "both" },
  { label: "热榜目录", value: "hotlist" },
  { label: "订阅目录", value: "subscription" },
];
const booleanOptions = [
  { label: "是", value: true },
  { label: "否", value: false },
];
const selectedRowKeys = computed(() => selectionMode.value === "filter" ? rows.value.map((row) => String(row.channelId)) : selectedChannelIds.value);
const selectedCount = computed(() => selectionMode.value === "filter" ? total.value : selectedChannelIds.value.length);
const hasSelection = computed(() => selectedCount.value > 0);
const batchActionLabel = computed(() => batchActionOptions.find((option) => option.value === batchAction.value)?.label || "批量治理");
const previewEligibleCount = computed(() => batchPreview.value?.eligibleCount ?? Math.max(0, (batchPreview.value?.matchedCount || 0) - (batchPreview.value?.blockedCount || 0)));
const batchCanSubmit = computed(() => Boolean(batchPreview.value && previewEligibleCount.value > 0 && !batchPreview.value.blockingReasonCodes?.length && batchReason.value.trim()));

function currentFilter() {
  return {
    ...(platformKey.value ? { platformKey: platformKey.value.trim() } : {}),
    ...(status.value ? { status: status.value } : {}),
    ...(collectMode.value ? { collectMode: collectMode.value } : {}),
    ...(capabilityFilter.value ? { capability: capabilityFilter.value } : {}),
    ...(sourceScope.value ? { sourceScope: sourceScope.value } : {}),
    ...(entryType.value ? { entryType: entryType.value } : {}),
    ...(inspirationType.value ? { inspirationType: inspirationType.value } : {}),
    ...(catalogVisibility.value ? { catalogVisibility: catalogVisibility.value } : {}),
    ...(followable.value ? { followable: followable.value } : {}),
    ...(configStatus.value ? { configStatus: configStatus.value } : {}),
    ...(complianceStatus.value ? { complianceStatus: complianceStatus.value } : {}),
    ...(manualRequired.value ? { manualRequired: manualRequired.value } : {}),
    ...(issueStatus.value ? { issueStatus: issueStatus.value } : {}),
    ...(keyword.value ? { keyword: keyword.value.trim() } : {}),
  };
}

function updateUrl(nextOffset = 0) {
  void router.replace({
    query: {
      ...(keyword.value ? { keyword: keyword.value } : {}),
      ...(platformKey.value ? { platformKey: platformKey.value } : {}),
      ...(status.value ? { status: status.value } : {}),
      ...(collectMode.value ? { collectMode: collectMode.value } : {}),
      ...(capabilityFilter.value ? { capability: capabilityFilter.value } : {}),
      ...(sourceScope.value ? { sourceScope: sourceScope.value } : {}),
      ...(entryType.value ? { entryType: entryType.value } : {}),
      ...(inspirationType.value ? { inspirationType: inspirationType.value } : {}),
      ...(catalogVisibility.value ? { catalogVisibility: catalogVisibility.value } : {}),
      ...(followable.value ? { followable: followable.value } : {}),
      ...(configStatus.value ? { configStatus: configStatus.value } : {}),
      ...(complianceStatus.value ? { complianceStatus: complianceStatus.value } : {}),
      ...(manualRequired.value ? { manualRequired: manualRequired.value } : {}),
      ...(issueStatus.value ? { issueStatus: issueStatus.value } : {}),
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
    const page = await listAdminChannels({
      platformKey: platformKey.value.trim(),
      keyword: keyword.value.trim(),
      status: status.value,
      collectMode: collectMode.value,
      capability: capabilityFilter.value,
      sourceScope: sourceScope.value,
      entryType: entryType.value,
      inspirationType: inspirationType.value,
      catalogVisibility: catalogVisibility.value,
      followable: followable.value,
      configStatus: configStatus.value,
      complianceStatus: complianceStatus.value,
      manualRequired: manualRequired.value,
      issueStatus: issueStatus.value,
      limit: limit.value,
      offset: offset.value,
    });
    if (currentRequestId !== requestId) return;
    rows.value = page.records || [];
    total.value = page.totalCount || 0;
  } catch (reason) {
    if (currentRequestId !== requestId) return;
    error.value = reason instanceof Error ? reason.message : "渠道列表加载失败";
  } finally {
    if (currentRequestId === requestId) loading.value = false;
  }
}
function search() { offset.value = 0; clearSelection(); updateUrl(); void load(); }
function changePage(nextOffset: number) { offset.value = nextOffset; updateUrl(nextOffset); void load(); }
function changeLimit(value: unknown) { limit.value = Number(value) || 30; search(); }
function openChannel(channel: AdminChannel) { void router.push({ path: `/admin/inspiration/news/channels/${channel.channelId}`, query: route.query }); }
function capability(channel: AdminChannel) { if (channel.hotlistEnabled && channel.subscriptionEnabled) return "双能力"; if (channel.hotlistEnabled) return "仅热榜"; if (channel.subscriptionEnabled) return "仅订阅"; return "未启用"; }

function clearSelection() {
  selectedChannelIds.value = [];
  selectionMode.value = "page";
}

function updateSelectedRows(keys: Array<string | number>) {
  selectionMode.value = "page";
  selectedChannelIds.value = keys.map((key) => String(key));
}

function selectAllFiltered() {
  if (!total.value) return;
  selectionMode.value = "filter";
  selectedChannelIds.value = [];
}

function openBatch() {
  batchStage.value = "form";
  batchAction.value = "set_catalog_visible";
  batchCatalog.value = "both";
  batchVisible.value = true;
  batchFollowable.value = true;
  batchPlatformId.value = null;
  batchHotlistEnabled.value = true;
  batchSubscriptionEnabled.value = true;
  batchReason.value = "";
  batchError.value = "";
  batchPreview.value = null;
  batchJobId.value = null;
  batchOpen.value = true;
}

function closeBatch() {
  if (batchLoading.value) return;
  batchOpen.value = false;
  batchPreview.value = null;
  batchError.value = "";
}

function batchTargetIds() {
  return selectionMode.value === "filter" ? [] : selectedChannelIds.value
    .map((id) => Number(id))
    .filter((id) => Number.isInteger(id) && id > 0);
}

function batchPayload() {
  return {
    action: batchAction.value,
    filter: currentFilter(),
    channelIds: batchTargetIds(),
    catalog: batchCatalog.value,
    visible: batchVisible.value,
    followable: batchFollowable.value,
    ...(batchPlatformId.value ? { platformId: batchPlatformId.value } : {}),
    hotlistEnabled: batchHotlistEnabled.value,
    subscriptionEnabled: batchSubscriptionEnabled.value,
    reason: batchReason.value.trim(),
  };
}

async function previewBatch() {
  batchLoading.value = true;
  batchError.value = "";
  try {
    if (batchAction.value === "change_platform" && !batchPlatformId.value) {
      throw new Error("请选择目标平台");
    }
    if (batchAction.value === "change_capability" && !batchHotlistEnabled.value && !batchSubscriptionEnabled.value) {
      throw new Error("至少保留一种渠道能力");
    }
    batchPreview.value = await previewAdminBatch(batchPayload());
    batchStage.value = "preview";
  } catch (reason) {
    batchError.value = reason instanceof Error ? reason.message : "批量影响预览失败";
  } finally {
    batchLoading.value = false;
  }
}

function newBatchIdempotencyKey() {
  return globalThis.crypto?.randomUUID?.() || `admin-batch-${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

async function submitBatch() {
  if (!batchPreview.value || !batchCanSubmit.value) return;
  batchLoading.value = true;
  batchError.value = "";
  try {
    const result = await submitAdminBatch({
      previewToken: batchPreview.value.previewToken,
      idempotencyKey: newBatchIdempotencyKey(),
      reason: batchReason.value.trim(),
    });
    batchJobId.value = result.jobId ?? null;
    batchNotice.value = result.alreadyActive ? `已有批量任务正在处理：Job ${result.jobId ?? "未知"}` : `${batchActionLabel.value}任务已受理：Job ${result.jobId ?? "未知"}`;
    closeBatch();
    clearSelection();
    await load();
  } catch (reason) {
    batchError.value = reason instanceof Error ? reason.message : "批量任务提交失败";
  } finally {
    batchLoading.value = false;
  }
}

function openBatchJob() {
  if (!batchJobId.value) return;
  void router.push(`/admin/inspiration/news/batches/${batchJobId.value}`);
}

function openCreate() {
  editorChannel.value = null;
  editorError.value = "";
  editorOpen.value = true;
}

function openEdit(channel: AdminChannel) {
  editorChannel.value = channel;
  editorError.value = "";
  editorOpen.value = true;
}

async function submitChannel(payload: AdminChannelCreatePayload | AdminChannelUpdatePayload) {
  editorError.value = "";
  editorLoading.value = true;
  try {
    if (!editorChannel.value) {
      await createAdminChannel(payload as AdminChannelCreatePayload);
      editorOpen.value = false;
      await load();
      return;
    }
    const updatePayload = payload as AdminChannelUpdatePayload;
    pendingPayload.value = updatePayload;
    previewError.value = "";
    previewOpen.value = true;
    previewLoading.value = true;
    preview.value = await previewAdminChannelChange(updatePayload);
  } catch (reason) {
    const message = reason instanceof Error ? reason.message : "渠道操作失败";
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
    await updateAdminChannel({ ...pendingPayload.value, previewToken: preview.value.previewToken });
    cancelPreview();
    editorOpen.value = false;
    await load();
  } catch (reason) {
    previewError.value = reason instanceof Error ? reason.message : "渠道更新失败";
  } finally {
    previewLoading.value = false;
  }
}
watch(() => route.query, (query) => {
  keyword.value = String(query["keyword"] || "");
  platformKey.value = String(query["platformKey"] || "");
  status.value = String(query["status"] || "");
  collectMode.value = String(query["collectMode"] || "");
  capabilityFilter.value = String(query["capability"] || "");
  sourceScope.value = String(query["sourceScope"] || "");
  entryType.value = String(query["entryType"] || "");
  inspirationType.value = String(query["inspirationType"] || "");
  catalogVisibility.value = String(query["catalogVisibility"] || "");
  followable.value = String(query["followable"] || "");
  configStatus.value = String(query["configStatus"] || "");
  complianceStatus.value = String(query["complianceStatus"] || "");
  manualRequired.value = String(query["manualRequired"] || "");
  issueStatus.value = String(query["issueStatus"] || "");
  limit.value = Number(query["limit"] || 30);
  offset.value = Number(query["offset"] || 0);
});
onMounted(load);
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar"><div><h2>渠道管理</h2><p>渠道是采集、订阅、目录和状态治理的核心运行对象。</p></div><div class="admin-toolbar-actions"><AppButton :icon="Plus" type="primary" @click="openCreate">新增渠道</AppButton><AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton></div></div>
    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />
    <AppAlert v-if="batchNotice" type="info" show-icon full-width :message="batchNotice">
      <AppButton v-if="batchJobId" type="link" size="small" @click="openBatchJob">查看任务详情</AppButton>
    </AppAlert>
    <AppCard v-if="hasSelection" class="admin-selection-bar">
      <div class="admin-selection-content">
        <strong>已选择 {{ formatCount(selectedCount) }} 条渠道</strong>
        <span v-if="selectionMode === 'filter'">当前为按筛选条件全选，执行前会重新校验命中范围。</span>
        <span v-else>当前只选择了已加载页面中的渠道。</span>
        <div class="admin-selection-actions">
          <AppButton v-if="selectionMode !== 'filter' && total > selectedCount" size="small" @click="selectAllFiltered">按当前筛选全选 {{ formatCount(total) }} 条</AppButton>
          <AppButton size="small" :icon="Layers3" type="primary" @click="openBatch">批量治理</AppButton>
          <AppButton size="small" @click="clearSelection">取消选择</AppButton>
        </div>
      </div>
    </AppCard>
    <AppCard class="admin-filter-card"><div class="admin-filter-grid"><AppInput v-model:value="keyword" placeholder="搜索渠道名称、Key" @keyup.enter="search"><template #prefix><Search class="size-4 text-studio-faint" /></template></AppInput><AppInput v-model:value="platformKey" placeholder="平台 Key" @keyup.enter="search" /><AppSelect :value="status" :options="statusOptions" @update:value="status = String($event || '')" /><AppSelect :value="collectMode" :options="modeOptions" @update:value="collectMode = String($event || '')" /><AppSelect :value="capabilityFilter" :options="capabilityOptions" @update:value="capabilityFilter = String($event || '')" /><AppSelect :value="sourceScope" :options="sourceScopeOptions" @update:value="sourceScope = String($event || '')" /><AppSelect :value="entryType" :options="entryTypeOptions" @update:value="entryType = String($event || '')" /><AppSelect :value="inspirationType" :options="inspirationTypeOptions" @update:value="inspirationType = String($event || '')" /><AppSelect :value="catalogVisibility" :options="catalogVisibilityOptions" @update:value="catalogVisibility = String($event || '')" /><AppSelect :value="followable" :options="yesNoOptions" @update:value="followable = String($event || '')" /><AppSelect :value="configStatus" :options="configStatusOptions" @update:value="configStatus = String($event || '')" /><AppSelect :value="complianceStatus" :options="complianceStatusOptions" @update:value="complianceStatus = String($event || '')" /><AppSelect :value="manualRequired" :options="yesNoOptions" @update:value="manualRequired = String($event || '')" /><AppSelect :value="issueStatus" :options="issueStatusOptions" @update:value="issueStatus = String($event || '')" /><AppButton type="primary" @click="search">查询</AppButton><AppButton v-if="hasFilters" @click="keyword = ''; platformKey = ''; status = ''; collectMode = ''; capabilityFilter = ''; sourceScope = ''; entryType = ''; inspirationType = ''; catalogVisibility = ''; followable = ''; configStatus = ''; complianceStatus = ''; manualRequired = ''; issueStatus = ''; search()">清空筛选</AppButton></div></AppCard>
    <AppCard :loading="loading"><AppDataTable :columns="columns" :rows="rows" row-key="channelId" :selectable="true" :selected-row-keys="selectedRowKeys" empty-text="当前筛选没有渠道" @update:selected-row-keys="updateSelectedRows"><template #cell-channelName="{ record }"><button class="admin-link-button" @click="openChannel(record)"><strong>{{ record.channelName }}</strong><small>{{ record.channelKey }} · {{ labelOf(record.sourceScope) }}</small></button></template><template #cell-platformName="{ record }">{{ record.platformName || "未归属平台" }}<small class="admin-cell-subtitle">{{ record.platformKey || "-" }}</small></template><template #cell-capability="{ record }"><AppTag :color="record.hotlistEnabled && record.subscriptionEnabled ? 'purple' : record.hotlistEnabled ? 'blue' : record.subscriptionEnabled ? 'green' : 'orange'">{{ capability(record) }}</AppTag></template><template #cell-collectMode="{ record }">{{ labelOf(record.collectMode) }}</template><template #cell-lifecycleStatus="{ record }"><AppTag :color="record.lifecycleStatus === 'active' ? 'green' : record.lifecycleStatus === 'disabled' ? 'red' : 'orange'">{{ labelOf(record.lifecycleStatus) }}</AppTag></template><template #cell-collectable="{ record }"><AppTag :color="record.collectable ? 'green' : 'orange'">{{ record.collectable ? '可执行' : '阻断' }}</AppTag><small v-if="!record.collectable" class="admin-cell-subtitle">{{ record.collectBlockReasonCode || "未知原因" }}</small></template><template #cell-lastSuccessTime="{ record }">{{ formatAdminTime(record.lastSuccessTime) }}</template><template #cell-action="{ record }"><div class="admin-row-actions"><AppButton type="link" size="small" :icon="Pencil" @click="openEdit(record)">编辑</AppButton><AppButton type="link" size="small" @click="openChannel(record)">详情</AppButton></div></template></AppDataTable><div class="admin-list-footer"><span class="admin-result-note">共 {{ formatCount(total) }} 条，服务端物理分页</span><AppSelect :value="limit" :options="pageSizes" size="small" @update:value="changeLimit" /><AppPagination :limit="limit" :offset="offset" :total="total" :loading="loading" @change="changePage" /></div></AppCard>

    <InspirationNewsAdminChannelEditor :open="editorOpen" :channel="editorChannel" :loading="editorLoading" :error="editorError" @update:open="editorOpen = $event" @submit="submitChannel" />
    <InspirationNewsAdminChangePreview :open="previewOpen" :preview="preview" :error="previewError" :confirm-loading="previewLoading" title="确认渠道变更" @update:open="previewOpen = $event" @cancel="cancelPreview" @confirm="confirmPreview" />
    <AppModal
      :open="batchOpen"
      :title="batchStage === 'form' ? `批量治理：${batchActionLabel}` : '确认批量治理影响'"
      :description="batchStage === 'form' ? '先选择动作和参数，再生成服务端影响预览。' : '执行只使用服务端冻结的预览快照，阻断对象不会进入任务。'"
      size="lg"
      :confirm-loading="batchLoading"
      :mask-closable="false"
      @update:open="batchOpen = $event"
    >
      <div v-if="batchError" class="mb-4"><AppAlert type="error" show-icon full-width :message="batchError" /></div>
      <div v-if="batchStage === 'form'" class="batch-form-grid">
        <label class="batch-field"><span>治理动作</span><AppSelect :value="batchAction" :options="batchActionOptions" @update:value="batchAction = $event as AdminBatchAction" /></label>
        <label v-if="batchAction === 'set_catalog_visible'" class="batch-field"><span>目录范围</span><AppSelect :value="batchCatalog" :options="catalogOptions" @update:value="batchCatalog = $event as 'hotlist' | 'subscription' | 'both'" /></label>
        <label v-if="batchAction === 'set_catalog_visible'" class="batch-field"><span>是否展示</span><AppSelect :value="batchVisible" :options="booleanOptions" @update:value="batchVisible = Boolean($event)" /></label>
        <label v-if="batchAction === 'set_followable'" class="batch-field"><span>是否允许新关注</span><AppSelect :value="batchFollowable" :options="booleanOptions" @update:value="batchFollowable = Boolean($event)" /></label>
        <label v-if="batchAction === 'change_platform'" class="batch-field"><span>目标平台</span><InspirationNewsAdminPlatformPicker v-model="batchPlatformId" /></label>
        <label v-if="batchAction === 'change_capability'" class="batch-field"><span>热榜能力</span><AppSelect :value="batchHotlistEnabled" :options="booleanOptions" @update:value="batchHotlistEnabled = Boolean($event)" /></label>
        <label v-if="batchAction === 'change_capability'" class="batch-field"><span>订阅能力</span><AppSelect :value="batchSubscriptionEnabled" :options="booleanOptions" @update:value="batchSubscriptionEnabled = Boolean($event)" /></label>
        <div class="batch-selection-summary"><AppTag color="blue">{{ selectionMode === 'filter' ? '按筛选快照' : '明确渠道 ID' }}</AppTag><span>将处理 {{ formatCount(selectedCount) }} 条渠道，当前筛选条件会一并冻结。</span></div>
        <label class="batch-field batch-field-wide"><span>处理原因 <em>必填</em></span><AppTextarea v-model:value="batchReason" :rows="3" placeholder="说明本次批量治理的原因和预期影响" /></label>
      </div>
      <div v-else-if="batchPreview" class="batch-preview-stack">
        <div class="batch-preview-metrics"><div><span>筛选命中</span><strong>{{ formatCount(batchPreview.matchedCount) }}</strong></div><div><span>可执行</span><strong>{{ formatCount(previewEligibleCount) }}</strong></div><div><span>阻断</span><strong>{{ formatCount(batchPreview.blockedCount) }}</strong></div><div><span>已有订阅</span><strong>{{ formatCount(batchPreview.affectedSubscriptionCount) }}</strong></div><div><span>工作区</span><strong>{{ formatCount(batchPreview.affectedWorkspaceCount) }}</strong></div></div>
        <AppAlert v-if="batchPreview.blockedCount" type="warning" show-icon full-width message="部分渠道会被阻断或在执行时跳过，系统不会强行修改这些对象。" />
        <AppAlert v-if="batchPreview.blockingReasonCodes?.length" type="error" show-icon full-width message="预览存在阻断原因，请返回修改筛选或动作参数."><template #default><div class="flex flex-wrap gap-2"><AppTag v-for="code in batchPreview.blockingReasonCodes" :key="code" color="orange">{{ code }}</AppTag></div></template></AppAlert>
        <div class="batch-preview-meta"><span>动作：{{ batchActionLabel }}</span><span>风险：{{ labelOf(batchPreview.riskLevel) }}</span><span>快照有效至：{{ formatAdminTime(batchPreview.expiresTime) }}</span></div>
        <label class="batch-field"><span>处理原因 <em>必填</em></span><AppTextarea v-model:value="batchReason" :rows="3" placeholder="说明本次批量治理的原因和预期影响" /></label>
      </div>
      <template #footer>
        <AppButton :disabled="batchLoading" @click="batchStage === 'preview' ? batchStage = 'form' : closeBatch()">{{ batchStage === 'preview' ? '返回修改' : '取消' }}</AppButton>
        <AppButton v-if="batchStage === 'form'" type="primary" :loading="batchLoading" @click="previewBatch">生成影响预览</AppButton>
        <AppButton v-else type="primary" :disabled="!batchCanSubmit" :loading="batchLoading" @click="submitBatch">确认创建任务</AppButton>
      </template>
    </AppModal>
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-toolbar-actions, .admin-row-actions { display: inline-flex; align-items: center; gap: 10px; }
.admin-page-toolbar h2 { margin: 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-selection-bar { padding: 12px 16px; }
.admin-selection-content { display: flex; flex-wrap: wrap; align-items: center; gap: 10px 14px; }
.admin-selection-content > span { color: #737782; font-size: 13px; }
.admin-selection-actions { display: inline-flex; flex-wrap: wrap; gap: 8px; margin-left: auto; }
.admin-filter-card { padding: 14px 16px; }
.admin-filter-grid { display: grid; grid-template-columns: minmax(220px, 1.4fr) repeat(4, minmax(140px, 0.75fr)) auto auto; gap: 10px; align-items: center; }
.admin-link-button { display: grid; gap: 3px; padding: 0; border: 0; background: transparent; color: #2563eb; text-align: left; cursor: pointer; }
.admin-link-button small, .admin-cell-subtitle { color: #8b909b; font-size: 12px; }
.admin-cell-subtitle { display: block; margin-top: 3px; }
.admin-list-footer { display: flex; align-items: center; justify-content: flex-end; gap: 12px; padding-top: 14px; }
.admin-result-note { margin-right: auto; color: #81858f; font-size: 12px; }
.batch-form-grid, .batch-preview-stack { display: grid; gap: 16px; }
.batch-form-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
.batch-field { display: grid; gap: 7px; color: #555b66; font-size: 13px; }
.batch-field-wide, .batch-selection-summary { grid-column: 1 / -1; }
.batch-field em { color: #dc2626; font-style: normal; }
.batch-selection-summary { display: flex; align-items: center; gap: 10px; padding: 11px 13px; border: 1px solid #e5e7eb; border-radius: 8px; background: #fafbfc; color: #6b7280; font-size: 13px; }
.batch-preview-metrics { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 10px; }
.batch-preview-metrics > div { display: grid; gap: 5px; padding: 12px; border: 1px solid #e5e7eb; border-radius: 8px; background: #fafbfc; }
.batch-preview-metrics span { color: #737782; font-size: 12px; }
.batch-preview-metrics strong { color: #20232a; font-size: 20px; line-height: 24px; }
.batch-preview-meta { display: flex; flex-wrap: wrap; gap: 12px 20px; color: #737782; font-size: 12px; }
@media (max-width: 1100px) { .admin-filter-grid { grid-template-columns: repeat(3, minmax(150px, 1fr)); } }
@media (max-width: 900px) { .batch-preview-metrics { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
@media (max-width: 720px) { .admin-page-toolbar { display: block; } .admin-toolbar-actions { margin-top: 12px; } .admin-filter-grid, .batch-form-grid { grid-template-columns: 1fr; } .admin-list-footer { align-items: stretch; flex-direction: column; } .admin-result-note { margin-right: 0; } .admin-selection-actions { width: 100%; margin-left: 0; } .batch-preview-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
</style>
