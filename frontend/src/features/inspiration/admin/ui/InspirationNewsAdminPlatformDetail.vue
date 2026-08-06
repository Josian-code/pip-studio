<script setup lang="ts">
import { ArrowLeft, Pencil, RefreshCw } from "lucide-vue-next";
import { AppAlert, AppButton, AppCard, AppDataTable, AppPagination, AppTag } from "@/shared/ui";

import { formatAdminTime, formatCount, labelOf } from "../model";
import { useAdminPlatformDetailRuntime } from "../model/runtime/useAdminPlatformDetailRuntime";
import InspirationNewsAdminChangePreview from "./InspirationNewsAdminChangePreview.vue";
import InspirationNewsAdminPlatformEditor from "./InspirationNewsAdminPlatformEditor.vue";

const {
  route,
  router,
  platformKey,
  platform,
  channels,
  channelTotal,
  channelOffset,
  channelLimit,
  runSummary,
  userSummary,
  loading,
  error,
  editorOpen,
  editorError,
  editorLoading,
  previewOpen,
  previewLoading,
  previewError,
  preview,
  capability,
  openChannel,
  summaryValue,
  openEdit,
  submitPlatform,
  cancelPreview,
  confirmPreview,
  load,
  changeChannelPage,
  channelColumns,
} = useAdminPlatformDetailRuntime();
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar"><div><AppButton type="link" size="small" :icon="ArrowLeft" @click="router.push({ path: '/admin/inspiration/news/platforms', query: route.query })">返回平台列表</AppButton><h2>{{ platform?.platformName || platformKey }}</h2><p>{{ platform?.platformKey }} · 平台资料、渠道结构、运行和用户摘要</p></div><div class="admin-toolbar-actions"><AppButton :icon="Pencil" :disabled="!platform" @click="openEdit">编辑平台</AppButton><AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton></div></div>
    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />

    <div class="admin-detail-grid">
      <AppCard title="平台资料" :loading="loading"><dl class="admin-detail-list"><div><dt>平台 Key</dt><dd>{{ platform?.platformKey || "-" }}</dd></div><div><dt>平台类型</dt><dd>{{ labelOf(platform?.platformType) }}</dd></div><div><dt>区域 / 语言</dt><dd>{{ platform?.region || "-" }} / {{ platform?.language || "-" }}</dd></div><div><dt>生命周期</dt><dd><AppTag :color="platform?.lifecycleStatus === 'active' ? 'green' : 'orange'">{{ labelOf(platform?.lifecycleStatus) }}</AppTag></dd></div><div><dt>目录入口</dt><dd>{{ platform?.catalogVisible ? "可见" : "隐藏" }}</dd></div><div><dt>最后修改</dt><dd>{{ formatAdminTime(platform?.updateTime) }}</dd></div></dl></AppCard>
      <AppCard title="运行摘要" :loading="loading"><dl class="admin-detail-list"><div><dt>健康状态</dt><dd>{{ labelOf(summaryValue(runSummary, "healthStatus") || platform?.healthStatus) }}</dd></div><div><dt>可执行渠道</dt><dd>{{ formatCount(summaryValue(runSummary, "collectableChannelCount") ?? platform?.collectableChannelCount) }}</dd></div><div><dt>异常渠道</dt><dd>{{ formatCount(summaryValue(runSummary, "abnormalChannelCount") ?? platform?.abnormalChannelCount) }}</dd></div><div><dt>最近成功</dt><dd>{{ formatAdminTime(summaryValue(runSummary, "lastSuccessTime") || platform?.lastSuccessTime) }}</dd></div><div><dt>订阅数</dt><dd>{{ formatCount(summaryValue(userSummary, "subscriptionCount") ?? platform?.subscriptionCount) }}</dd></div><div><dt>收藏用户</dt><dd>{{ formatCount(summaryValue(userSummary, "favoriteUserCount") ?? platform?.favoriteUserCount) }}</dd></div></dl></AppCard>
    </div>

    <AppCard title="平台渠道"><AppDataTable :columns="channelColumns" :rows="channels" row-key="channelId" empty-text="该平台暂无渠道"><template #cell-channelName="{ record }"><button class="admin-link-button" @click="openChannel(record)"><strong>{{ record.channelName }}</strong><small>{{ record.channelKey }}</small></button></template><template #cell-capability="{ record }"><AppTag :color="record.hotlistEnabled && record.subscriptionEnabled ? 'purple' : record.hotlistEnabled ? 'blue' : record.subscriptionEnabled ? 'green' : 'orange'">{{ capability(record) }}</AppTag></template><template #cell-collectMode="{ record }">{{ labelOf(record.collectMode) }}</template><template #cell-lifecycleStatus="{ record }"><AppTag :color="record.lifecycleStatus === 'active' ? 'green' : 'orange'">{{ labelOf(record.lifecycleStatus) }}</AppTag></template><template #cell-collectable="{ record }"><AppTag :color="record.collectable ? 'green' : 'orange'">{{ record.collectable ? '可执行' : '阻断' }}</AppTag></template><template #cell-lastSuccessTime="{ record }">{{ formatAdminTime(record.lastSuccessTime) }}</template><template #cell-action="{ record }"><AppButton type="link" size="small" @click="openChannel(record)">详情</AppButton></template></AppDataTable><AppPagination class="admin-pagination" :limit="channelLimit" :offset="channelOffset" :total="channelTotal" :loading="loading" @change="changeChannelPage" /></AppCard>

    <InspirationNewsAdminPlatformEditor :open="editorOpen" :platform="platform" :loading="editorLoading" :error="editorError" @update:open="editorOpen = $event" @submit="submitPlatform" />
    <InspirationNewsAdminChangePreview :open="previewOpen" :preview="preview" :error="previewError" :confirm-loading="previewLoading" title="确认平台变更" @update:open="previewOpen = $event" @cancel="cancelPreview" @confirm="confirmPreview" />
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-toolbar-actions { display: inline-flex; align-items: center; gap: 10px; }
.admin-page-toolbar h2 { margin: 6px 0 0; font-size: 21px; line-height: 28px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-detail-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px; }
.admin-detail-list { display: grid; gap: 0; margin: 0; }
.admin-detail-list div { display: flex; justify-content: space-between; gap: 18px; padding: 11px 0; border-bottom: 1px solid #eceef2; }
.admin-detail-list div:first-child { padding-top: 0; }
.admin-detail-list div:last-child { padding-bottom: 0; border-bottom: 0; }
.admin-detail-list dt { color: #7e838e; font-size: 13px; }
.admin-detail-list dd { margin: 0; color: #242831; font-size: 13px; text-align: right; }
.admin-link-button { display: grid; gap: 3px; padding: 0; border: 0; background: transparent; color: #2563eb; text-align: left; cursor: pointer; }
.admin-link-button small { color: #8b909b; font-size: 12px; }
@media (max-width: 760px) { .admin-page-toolbar { display: block; } .admin-toolbar-actions { margin-top: 12px; } .admin-detail-grid { grid-template-columns: 1fr; } }
</style>
