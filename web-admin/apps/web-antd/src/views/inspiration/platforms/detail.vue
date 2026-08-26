<script setup lang="ts">
import type { VxeTableGridOptions } from '#/adapter/vxe-table';

import type {
  AdminChannel,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
} from '#/features/inspiration/api';

import { watch } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Avatar,
  Button,
  Card,
  Empty,
  Skeleton,
  Space,
  Tag,
  message,
} from 'ant-design-vue';
import { ArrowLeft, Pencil, RefreshCw } from 'lucide-vue-next';

import { useVbenVxeGrid } from '#/adapter/vxe-table';
import {
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminPlatformDetailRuntime } from '#/features/inspiration/model/runtime/useAdminPlatformDetailRuntime';
import { getPipAssetUrl } from '#/lib/pip-entry';

import PlatformEditorDrawer from './platform-editor-drawer.vue';

const {
  route,
  router,
  platformKey,
  platform,
  loading,
  error,
  editorOpen,
  editorError,
  editorLoading,
  capability,
  openChannel,
  openEdit,
  submitPlatform,
  queryChannels,
  load,
} = useAdminPlatformDetailRuntime();

const channelGridOptions: VxeTableGridOptions<AdminChannel> = {
  columns: [
    {
      align: 'left',
      field: 'channelName',
      headerAlign: 'left',
      minWidth: 240,
      slots: { default: 'channelName' },
      title: '渠道',
    },
    {
      field: 'capability',
      minWidth: 120,
      slots: { default: 'capability' },
      title: '能力',
    },
    {
      field: 'collectMode',
      minWidth: 120,
      slots: { default: 'collectMode' },
      title: '采集方式',
    },
    {
      field: 'lifecycleStatus',
      minWidth: 120,
      slots: { default: 'lifecycleStatus' },
      title: '生命周期',
    },
    {
      field: 'collectable',
      minWidth: 120,
      slots: { default: 'collectable' },
      title: '采集运行',
    },
    {
      field: 'lastSuccessTime',
      minWidth: 160,
      slots: { default: 'lastSuccessTime' },
      title: '最近成功',
    },
    {
      field: 'action',
      fixed: 'right',
      slots: { default: 'action' },
      title: '操作',
      width: 80,
    },
  ],
  align: 'center',
  cellConfig: {
    height: 68,
  },
  headerAlign: 'center',
  keepSource: true,
  pagerConfig: {
    currentPage: 1,
    pageSize: 10,
    pageSizes: [10],
  },
  proxyConfig: {
    autoLoad: true,
    ajax: {
      query: async ({ page }) =>
        queryChannels(page.currentPage, page.pageSize),
    },
  },
  rowConfig: {
    keyField: 'channelId',
  },
  toolbarConfig: {
    custom: true,
    export: false,
    refresh: true,
    search: false,
    zoom: true,
  },
};

const [ChannelGrid, channelGridApi] = useVbenVxeGrid<AdminChannel>({
  gridOptions: channelGridOptions,
});

watch(platformKey, () => {
  void channelGridApi.reload();
});

function platformLogoUrl(value: null | string | undefined) {
  return getPipAssetUrl(value, import.meta.env.BASE_URL);
}

function lifecycleColor(value: unknown) {
  if (value === 'active') return 'green';
  if (value === 'disabled') return 'red';
  if (value === 'restricted') return 'volcano';
  return 'orange';
}

function incrementText(value: unknown) {
  const number = Number(value ?? 0);
  if (!Number.isFinite(number)) return '+0';
  return `${number >= 0 ? '+' : ''}${formatCount(number)}`;
}

function countText(value: unknown) {
  return formatCount(
    value === null || value === undefined || value === '' ? 0 : value,
  );
}

function weightText(value: unknown) {
  if (value === null || value === undefined || value === '') return '未设置';
  return Number(value).toFixed(2);
}

function goBack() {
  void router.push({
    path: '/admin/inspiration/news/platforms',
    query: route.query,
  });
}

function changeEditorOpen(open: boolean) {
  if (!editorLoading.value) editorOpen.value = open;
}

async function handleSubmit(
  payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload,
) {
  await submitPlatform(payload);
  if (!editorOpen.value && !editorError.value) {
    message.success('平台已更新');
  }
}

async function refreshPage() {
  await Promise.all([load(), channelGridApi.reload()]);
}
</script>

<template>
  <Page
    content-class="space-y-4"
    :description="`${platform?.platformKey || platformKey} · 平台概要、基本信息和渠道列表`"
    :title="platform?.platformName || platformKey || '平台详情'"
  >
    <template #extra>
      <Space wrap>
        <Button type="link" @click="goBack">
          <template #icon><ArrowLeft :size="16" /></template>
          返回平台管理
        </Button>
        <Button :disabled="!platform" @click="openEdit">
          <template #icon><Pencil :size="16" /></template>
          编辑平台
        </Button>
        <Button :loading="loading" @click="refreshPage">
          <template #icon><RefreshCw :size="16" /></template>
          刷新
        </Button>
      </Space>
    </template>

    <Alert v-if="error" :message="error" show-icon type="error">
      <template #action>
        <Button size="small" @click="load">重新加载</Button>
      </template>
    </Alert>

    <Card v-if="loading && !platform">
      <Skeleton active />
    </Card>

    <Card v-else-if="!platform">
      <Empty description="没有找到该平台">
        <Button type="primary" @click="goBack">返回平台管理</Button>
      </Empty>
    </Card>

    <template v-else>
      <div class="space-y-4">
        <div class="flex items-center justify-between gap-4 px-1">
          <h2 class="text-base font-semibold">平台概要</h2>
          <span class="text-xs text-muted-foreground">
            数据截至 {{ formatAdminTime(platform.asOfTime) }}
          </span>
        </div>

        <section
          aria-label="平台概要数据"
          class="grid gap-4 sm:grid-cols-2 xl:grid-cols-5"
        >
          <Card class="h-full">
            <div class="text-sm text-muted-foreground">采集热点总数</div>
            <div class="mt-3 text-3xl font-semibold leading-none tabular-nums text-black">
              {{ countText(platform.activeHotspotCount) }}
            </div>
            <div class="mt-3 text-xs text-muted-foreground">
              所有热榜渠道 · 近 7 天
            </div>
          </Card>
          <Card class="h-full">
            <div class="text-sm text-muted-foreground">热榜渠道数</div>
            <div class="mt-3 text-3xl font-semibold leading-none tabular-nums text-black">
              {{ countText(platform.configuredHotlistChannelCount) }}
            </div>
            <div class="mt-3 text-xs text-muted-foreground">
              可用 {{ countText(platform.availableHotlistChannelCount) }} · 异常
              {{ countText(platform.abnormalHotlistChannelCount) }}
            </div>
          </Card>
          <Card class="h-full">
            <div class="text-sm text-muted-foreground">订阅渠道数</div>
            <div class="mt-3 text-3xl font-semibold leading-none tabular-nums text-black">
              {{ countText(platform.configuredSubscriptionChannelCount) }}
            </div>
            <div class="mt-3 text-xs text-muted-foreground">
              可用
              {{ countText(platform.availableSubscriptionChannelCount) }} · 异常
              {{ countText(platform.abnormalSubscriptionChannelCount) }}
            </div>
          </Card>
          <Card class="h-full">
            <div class="text-sm text-muted-foreground">渠道订阅用户数</div>
            <div class="mt-3 text-3xl font-semibold leading-none tabular-nums text-black">
              {{ countText(platform.subscriptionUserCount) }}
            </div>
            <div class="mt-3 text-xs text-muted-foreground">
              近 7 天 {{ incrementText(platform.subscriptionUserIncrement) }}
            </div>
          </Card>
          <Card class="h-full">
            <div class="text-sm text-muted-foreground">平台收藏用户数</div>
            <div class="mt-3 text-3xl font-semibold leading-none tabular-nums text-black">
              {{ countText(platform.favoriteUserCount) }}
            </div>
            <div class="mt-3 text-xs text-muted-foreground">
              近 7 天 {{ incrementText(platform.favoriteUserIncrement) }}
            </div>
          </Card>
        </section>

        <Card title="基本信息">
          <div class="grid gap-6 xl:grid-cols-[128px_minmax(0,1fr)]">
            <div class="flex items-start xl:border-r xl:pr-6">
              <Avatar
                shape="square"
                :size="64"
                :src="platformLogoUrl(platform.logoUrl) || undefined"
              >
                {{ platform.platformName.slice(0, 1) }}
              </Avatar>
            </div>

            <div
              class="grid min-w-0 grid-cols-1 gap-x-8 gap-y-5 sm:grid-cols-2 xl:grid-cols-3"
            >
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">平台名称</div>
                <div class="mt-1 truncate text-sm font-medium">
                  {{ platform.platformName }}
                </div>
              </div>
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">平台标识</div>
                <div class="mt-1 truncate font-mono text-sm font-medium">
                  {{ platform.platformKey }}
                </div>
              </div>
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">平台类型</div>
                <div class="mt-1 text-sm font-medium">
                  {{ labelOf(platform.platformType) }}
                </div>
              </div>
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">平台官网</div>
                <div class="mt-1 min-h-6 text-sm font-medium">
                  <a
                    v-if="platform.homeUrl"
                    class="break-all text-primary hover:underline"
                    :href="platform.homeUrl"
                    rel="noreferrer"
                    target="_blank"
                  >
                    {{ platform.homeUrl }}
                  </a>
                  <span v-else>未设置</span>
                </div>
              </div>
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">搜索别名</div>
                <div class="mt-1 flex min-h-6 flex-wrap items-center gap-1">
                  <Tag v-for="alias in platform.aliases" :key="alias">
                    {{ alias }}
                  </Tag>
                  <span v-if="!platform.aliases?.length">未设置</span>
                </div>
              </div>
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">平台归属</div>
                <div class="mt-1 text-sm font-medium">
                  {{ labelOf(platform.accessRegion, '未设置') }}
                </div>
              </div>
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">NSFW 平台</div>
                <div class="mt-1 min-h-6">
                  <Tag :color="platform.nsfw ? 'red' : 'default'">
                    {{ platform.nsfw ? '是' : '否' }}
                  </Tag>
                </div>
              </div>
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">前台显示</div>
                <div class="mt-1 min-h-6">
                  <Tag :color="platform.catalogVisible ? 'blue' : 'default'">
                    {{ platform.catalogVisible ? '是' : '否' }}
                  </Tag>
                </div>
              </div>
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">平台热度权重</div>
                <div class="mt-1 text-sm font-medium">
                  {{ weightText(platform.heatWeight) }}
                </div>
              </div>
              <div class="min-w-0">
                <div class="text-xs text-muted-foreground">目录排序值</div>
                <div class="mt-1 text-sm font-medium">
                  {{ platform.sortWeight ?? '未设置' }}
                </div>
              </div>
            </div>
          </div>
        </Card>

        <ChannelGrid table-title="渠道列表">
          <template #channelName="{ row }">
            <Button
              class="h-auto max-w-full p-0 text-left"
              type="link"
              @click="openChannel(row)"
            >
              <span class="truncate font-medium">{{ row.channelName }}</span>
            </Button>
          </template>
          <template #capability="{ row }">
            <Tag
              :color="
                row.hotlistEnabled && row.subscriptionEnabled
                  ? 'purple'
                  : row.hotlistEnabled
                    ? 'blue'
                    : row.subscriptionEnabled
                      ? 'green'
                      : 'default'
              "
            >
              {{ capability(row) }}
            </Tag>
          </template>
          <template #collectMode="{ row }">
            {{ labelOf(row.collectMode) }}
          </template>
          <template #lifecycleStatus="{ row }">
            <Tag :color="lifecycleColor(row.lifecycleStatus)">
              {{ labelOf(row.lifecycleStatus) }}
            </Tag>
          </template>
          <template #collectable="{ row }">
            <Tag :color="row.collectable ? 'green' : 'orange'">
              {{ row.collectable ? '可用' : '需关注' }}
            </Tag>
          </template>
          <template #lastSuccessTime="{ row }">
            {{ formatAdminTime(row.lastSuccessTime) }}
          </template>
          <template #action="{ row }">
            <Button size="small" type="link" @click="openChannel(row)">
              详情
            </Button>
          </template>
        </ChannelGrid>
      </div>
    </template>

    <PlatformEditorDrawer
      :error="editorError"
      :loading="editorLoading"
      :open="editorOpen"
      :platform="platform"
      @submit="handleSubmit"
      @update:open="changeEditorOpen"
    />
  </Page>
</template>
