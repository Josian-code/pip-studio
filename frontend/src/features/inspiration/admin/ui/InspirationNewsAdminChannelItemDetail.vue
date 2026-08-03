<script setup lang="ts">
import { computed, onMounted, ref, watch } from "vue";
import { ArrowLeft, ExternalLink, RefreshCw } from "lucide-vue-next";
import { useRoute, useRouter } from "vue-router";
import { AppAlert, AppButton, AppCard, AppTag } from "@/shared/ui";
import { getAdminChannel, getAdminChannelItem, type AdminChannel, type AdminChannelItem } from "../api";
import { formatAdminTime, labelOf } from "../model";

const route = useRoute();
const router = useRouter();
const channelId = computed(() => String(route.params["channelId"] || ""));
const itemId = computed(() => String(route.params["itemId"] || ""));
const channel = ref<AdminChannel | null>(null);
const item = ref<AdminChannelItem | null>(null);
const loading = ref(true);
const error = ref("");
let requestId = 0;

const originalUrl = computed(() => item.value?.canonicalUrl || item.value?.sourceUrl || "");

async function load() {
  const currentRequest = ++requestId;
  loading.value = true;
  error.value = "";
  try {
    const [channelResult, itemResult] = await Promise.all([
      getAdminChannel(channelId.value),
      getAdminChannelItem(channelId.value, itemId.value),
    ]);
    if (currentRequest !== requestId) return;
    channel.value = channelResult;
    item.value = itemResult;
  } catch (reason) {
    if (currentRequest !== requestId) return;
    error.value = reason instanceof Error ? reason.message : "渠道内容详情加载失败";
  } finally {
    if (currentRequest === requestId) loading.value = false;
  }
}

function back() {
  void router.push(`/admin/inspiration/news/channels/${encodeURIComponent(channelId.value)}`);
}

function openOriginal() {
  if (originalUrl.value) window.open(originalUrl.value, "_blank", "noopener,noreferrer");
}

watch(() => [channelId.value, itemId.value], load);
onMounted(load);
</script>

<template>
  <section class="admin-page-stack">
    <div class="admin-page-toolbar">
      <div>
        <AppButton type="link" :icon="ArrowLeft" @click="back">返回渠道详情</AppButton>
        <h2>{{ item?.title || "渠道内容详情" }}</h2>
        <p>{{ channel?.platformName || "未归属平台" }} · {{ channel?.channelName || channelId }}</p>
      </div>
      <div class="admin-toolbar-actions">
        <AppButton :icon="RefreshCw" :loading="loading" @click="load">刷新</AppButton>
        <AppButton v-if="originalUrl" type="primary" :icon="ExternalLink" @click="openOriginal">查看原始内容</AppButton>
      </div>
    </div>

    <AppAlert v-if="error" type="error" show-icon full-width :message="error" />

    <div class="admin-item-layout">
      <AppCard title="内容事实" :loading="loading">
        <div v-if="item" class="admin-item-body">
          <img v-if="item.coverUrl" class="admin-item-cover" :src="item.coverUrl" :alt="item.title" />
          <p v-if="item.summary" class="admin-item-summary">{{ item.summary }}</p>
          <div v-else class="admin-muted">该内容未记录摘要。</div>
        </div>
      </AppCard>

      <AppCard title="基础信息" :loading="loading">
        <dl class="admin-detail-list">
          <div><dt>内容 ID</dt><dd>{{ item?.itemId || itemId }}</dd></div>
          <div><dt>作者</dt><dd>{{ item?.author || "未记录" }}</dd></div>
          <div><dt>内容格式</dt><dd>{{ labelOf(item?.contentFormat) }}</dd></div>
          <div><dt>存在状态</dt><dd><AppTag :color="item?.presenceStatus === 'present' ? 'green' : 'orange'">{{ labelOf(item?.presenceStatus) }}</AppTag></dd></div>
          <div><dt>发布时间</dt><dd>{{ formatAdminTime(item?.publishedTime) }}</dd></div>
          <div><dt>Feed 时间</dt><dd>{{ formatAdminTime(item?.feedTime) }}</dd></div>
          <div><dt>最近采集</dt><dd>{{ formatAdminTime(item?.lastSeenTime) }}</dd></div>
          <div><dt>事实更新时间</dt><dd>{{ formatAdminTime(item?.updateTime) }}</dd></div>
        </dl>
      </AppCard>
    </div>

    <AppCard title="热度与来源" :loading="loading">
      <div class="admin-metric-grid">
        <div><span>原始排名</span><strong>{{ item?.currentRankNo ?? "未记录" }}</strong></div>
        <div><span>热点算法分</span><strong>{{ item?.heatScore ?? "未知" }}</strong></div>
        <div><span>原始热度</span><strong>{{ item?.currentRawHeatText || item?.currentRawHeatValue || "未记录" }}</strong></div>
        <div><span>热度证据</span><strong>{{ item?.heatAvailable ? "可用" : "不可用" }}</strong></div>
      </div>
      <dl class="admin-url-list">
        <div><dt>来源地址</dt><dd>{{ item?.sourceUrl || "未记录" }}</dd></div>
        <div><dt>规范地址</dt><dd>{{ item?.canonicalUrl || "未记录" }}</dd></div>
      </dl>
    </AppCard>
  </section>
</template>

<style scoped>
.admin-page-stack { display: grid; gap: 20px; }
.admin-page-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.admin-toolbar-actions { display: inline-flex; align-items: center; gap: 10px; }
.admin-page-toolbar h2 { max-width: 900px; margin: 6px 0 0; color: #242831; font-size: 21px; line-height: 29px; }
.admin-page-toolbar p { margin: 6px 0 0; color: #737782; font-size: 13px; line-height: 20px; }
.admin-item-layout { display: grid; grid-template-columns: minmax(0, 1.45fr) minmax(320px, .55fr); gap: 20px; }
.admin-item-body { display: grid; gap: 16px; }
.admin-item-cover { display: block; width: 100%; max-height: 460px; object-fit: contain; border: 1px solid #e7e9ee; border-radius: 8px; background: #f6f7f9; }
.admin-item-summary { margin: 0; color: #343840; font-size: 14px; line-height: 24px; white-space: pre-wrap; }
.admin-detail-list, .admin-url-list { display: grid; gap: 0; margin: 0; }
.admin-detail-list div, .admin-url-list div { display: flex; justify-content: space-between; gap: 18px; padding: 11px 0; border-bottom: 1px solid #eceef2; }
.admin-detail-list div:first-child, .admin-url-list div:first-child { padding-top: 0; }
.admin-detail-list div:last-child, .admin-url-list div:last-child { padding-bottom: 0; border-bottom: 0; }
.admin-detail-list dt, .admin-url-list dt { flex: 0 0 auto; color: #7e838e; font-size: 13px; }
.admin-detail-list dd, .admin-url-list dd { min-width: 0; margin: 0; color: #242831; font-size: 13px; text-align: right; overflow-wrap: anywhere; }
.admin-metric-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin-bottom: 18px; }
.admin-metric-grid > div { min-height: 72px; padding: 13px 14px; border: 1px solid #e7e9ee; border-radius: 8px; background: #fafbfc; }
.admin-metric-grid span, .admin-metric-grid strong { display: block; }
.admin-metric-grid span { color: #7e838e; font-size: 12px; }
.admin-metric-grid strong { margin-top: 8px; color: #242831; font-size: 18px; }
.admin-muted { color: #858a94; font-size: 13px; }
@media (max-width: 900px) { .admin-item-layout { grid-template-columns: 1fr; } .admin-metric-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 680px) { .admin-page-toolbar { display: block; } .admin-toolbar-actions { margin-top: 12px; } .admin-metric-grid { grid-template-columns: 1fr; } }
</style>
