<script setup lang="ts">
import type { VbenFormSchema } from '#/adapter/form';
import type { VxeTableGridOptions } from '#/adapter/vxe-table';
import type { AdminPlatformAccount } from '../api/platform-account-admin.api';

import { formatDateTime } from '@vben/utils';
import { Alert, Avatar, Button, Tag } from 'ant-design-vue';
import { Globe, Pencil } from 'lucide-vue-next';
import { ref, watch } from 'vue';
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRouter } from 'vue-router';

import { useVbenVxeGrid } from '#/adapter/vxe-table';
import { ACCOUNT_PUBLISH_CONTENT_LABELS } from '#/features/publish';

import {
  ADMIN_ACCOUNT_AUTH_STATUS_OPTIONS,
  ADMIN_ACCOUNT_QUERY_MAX_LENGTH,
  adminAccountAuthColor,
  adminAccountAuthLabel,
  adminAccountStatusLabel,
} from '../config/platform-account-admin.constant';
import { resolveSocialPlatformLogoUrl } from '../lib/social-platform-logo';
import { usePlatformAccountAdminRuntime } from '../model/usePlatformAccountAdminRuntime';
import PlatformAccountAvatar from './PlatformAccountAvatar.vue';
import PlatformAccountEditorDrawer from './PlatformAccountEditorDrawer.vue';

const props = withDefaults(
  defineProps<{ initialPlatformKey?: string; initialWorkspaceId?: string }>(),
  { initialPlatformKey: '', initialWorkspaceId: '' },
);
const runtime = usePlatformAccountAdminRuntime(
  props.initialPlatformKey,
  props.initialWorkspaceId,
);
const {
  permissionReady,
  permissionError,
  canRead,
  canEdit,
  canReadDirectory,
  platformKey,
  workspaceId,
  createUserId,
  query,
  authStatus,
  page,
  pageSize,
  total,
  records,
  loading,
  listError,
  success,
  platformOptions,
  platformOptionsLoading,
  platformOptionsError,
} = runtime;
const router = useRouter();
const editor = ref<InstanceType<typeof PlatformAccountEditorDrawer>>();
const assetBase = import.meta.env.BASE_URL;
const columns: VxeTableGridOptions<AdminPlatformAccount>['columns'] = [
  {
    field: 'name',
    title: '账号',
    minWidth: 240,
    slots: { default: 'account' },
  },
  {
    field: 'platformKey',
    title: '所属平台',
    minWidth: 180,
    slots: { default: 'platform' },
  },
  { field: 'workspaceName', title: '所属工作空间', minWidth: 180, slots: { default: 'workspace' } },
  {
    field: 'platformDeclaredContentTypes',
    title: '支持内容形式',
    minWidth: 180,
    slots: { default: 'contentTypes' },
  },
  {
    field: 'authStatus',
    title: '连接状态',
    minWidth: 180,
    slots: { default: 'authStatus' },
  },
  {
    field: 'status',
    title: '账号状态',
    minWidth: 110,
    slots: { default: 'status' },
  },
  {
    field: 'updateTime',
    title: '更新时间',
    minWidth: 180,
    slots: { default: 'updateTime' },
  },
  {
    field: 'action',
    title: '操作',
    width: 150,
    fixed: 'right' as const,
    slots: { default: 'action' },
  },
].map((column) => ({ ...column, align: 'left' }));

type Filters = {
  query?: string;
  platformKey?: string;
  workspaceId?: string;
  createUserId?: string;
  authStatus?: string;
};
const schema: VbenFormSchema[] = [
  {
    fieldName: 'query',
    label: '搜索账号',
    component: 'Input',
    componentProps: {
      allowClear: true,
      maxlength: ADMIN_ACCOUNT_QUERY_MAX_LENGTH,
      placeholder: '账号名称或外部标识',
    },
  },
  {
    fieldName: 'platformKey',
    label: '所属平台',
    component: 'Input',
    defaultValue: props.initialPlatformKey || undefined,
  },
  {
    fieldName: 'authStatus',
    label: '连接状态',
    component: 'Select',
    componentProps: {
      allowClear: true,
      placeholder: '全部状态',
      options: ADMIN_ACCOUNT_AUTH_STATUS_OPTIONS,
    },
  },
  {
    fieldName: 'workspaceId',
    label: '工作空间 ID',
    component: 'Input',
    defaultValue: props.initialWorkspaceId,
    componentProps: {
      allowClear: true,
      maxlength: 19,
      placeholder: '输入工作空间 ID',
    },
  },
  {
    fieldName: 'createUserId',
    label: '创建用户 ID',
    component: 'Input',
    componentProps: {
      allowClear: true,
      maxlength: 19,
      placeholder: '输入创建用户 ID',
    },
  },
];
const [AccountGrid, gridApi] = useVbenVxeGrid<AdminPlatformAccount>({
  formOptions: {
    collapsed: true,
    showCollapseButton: true,
    submitOnEnter: true,
    schema,
    wrapperClass: 'grid-cols-1 md:grid-cols-2 xl:grid-cols-4',
    handleSubmit: (values) =>
      queryAccounts(1, pageSize.value, values as Filters),
    handleReset: async () => {
      const filters: Filters = {
        query: '',
        platformKey: undefined,
        workspaceId: '',
        createUserId: '',
        authStatus: undefined,
      };
      await gridApi.formApi.resetForm({ values: filters });
      await queryAccounts(1, pageSize.value, filters);
    },
  },
  gridOptions: {
    columns,
    height: 'auto',
    headerAlign: 'left',
    keepSource: true,
    proxyConfig: { enabled: false },
    pagerConfig: {
      currentPage: 1,
      pageSize: pageSize.value,
      pageSizes: [10, 20, 30, 50, 100],
      total: 0,
    },
    cellConfig: { height: 78 },
    rowConfig: { keyField: 'rowKey' },
    toolbarConfig: {
      custom: true,
      export: false,
      refresh: { queryMethod: () => queryAccounts() },
      search: true,
      zoom: true,
    },
    virtualYConfig: { scrollToTopOnChange: true },
  },
  gridEvents: {
    pageChange: ({
      currentPage,
      pageSize: size,
    }: {
      currentPage: number;
      pageSize: number;
    }) => {
      void queryAccounts(size === pageSize.value ? currentPage : 1, size);
    },
  },
});
async function queryAccounts(
  nextPage = page.value,
  size = pageSize.value,
  filters?: Filters,
) {
  if (filters) {
    query.value = filters.query || '';
    platformKey.value = filters.platformKey || '';
    workspaceId.value = filters.workspaceId || '';
    createUserId.value = filters.createUserId || '';
    authStatus.value = filters.authStatus || undefined;
  }
  await runtime.loadPage(nextPage, size);
}
function openDetail(row: AdminPlatformAccount) {
  void router.push({
    name: 'SocialPlatformAccountDetail',
    params: { workspaceId: row.workspaceId, accountId: row.id },
    query: {
      platformKey: platformKey.value || undefined,
      workspaceId: workspaceId.value || undefined,
    },
  });
}
watch(
  [records, total, page, pageSize, loading],
  () =>
    gridApi.setGridOptions({
      data: records.value.map((row) => ({
        ...row,
        rowKey: `${row.workspaceId}:${row.id}`,
      })),
      loading: loading.value,
      pagerConfig: {
        currentPage: page.value,
        pageSize: pageSize.value,
        total: total.value,
      },
    }),
  { immediate: true },
);
watch(
  [canReadDirectory, platformOptions, platformOptionsLoading],
  () => {
    gridApi.setState({
      formOptions: {
        schema: schema.map((field) =>
          field.fieldName === 'platformKey'
            ? {
                ...field,
                component: canReadDirectory.value ? 'Select' : 'Input',
                componentProps: canReadDirectory.value
                  ? {
                      allowClear: true,
                      showSearch: true,
                      filterOption: false,
                      placeholder: '搜索平台名称或标识',
                      options: platformOptions.value,
                      loading: platformOptionsLoading.value,
                      onSearch: runtime.loadPlatformOptions,
                    }
                  : {
                      allowClear: true,
                      placeholder: '输入平台标识',
                      maxlength: 64,
                    },
              }
            : field,
        ),
      },
    });
  },
  { immediate: true },
);
onBeforeRouteLeave(() => editor.value?.canLeave() ?? true);
onBeforeRouteUpdate(() => editor.value?.canLeave() ?? true);
</script>

<template>
  <section class="flex h-full min-w-0 flex-col">
    <Alert
      v-if="permissionError"
      class="mb-4"
      type="error"
      show-icon
      :message="permissionError"
    />
    <Button v-if="permissionError" class="w-fit" @click="runtime.initialize()"
      >重新读取权限</Button
    >
    <p v-if="!permissionReady" role="status">正在读取账号管理权限…</p>
    <Alert
      v-else-if="!canRead && !permissionError"
      type="warning"
      show-icon
      message="当前账号没有用户账号读取权限。"
    />
    <template v-if="canRead">
      <Alert
        v-if="platformOptionsError"
        class="mb-4"
        type="warning"
        show-icon
        :message="platformOptionsError"
      />
      <Alert
        v-if="listError"
        class="mb-4"
        type="error"
        show-icon
        :message="listError"
      />
      <Alert
        v-if="success"
        class="mb-4"
        type="success"
        show-icon
        :message="success"
        closable
        @close="success = ''"
      />
      <AccountGrid class="min-h-96 flex-1" table-title="账号列表">
        <template #account="{ row }">
          <div class="flex min-w-0 items-center gap-3">
            <PlatformAccountAvatar :src="row.avatarUrl" :size="36" />
            <div class="min-w-0">
              <Button
                class="h-auto max-w-full p-0 text-left"
                type="link"
                @click="openDetail(row)"
                ><span class="block truncate font-medium">{{
                  row.name
                }}</span></Button
              >

            </div>
          </div>
        </template>
        <template #workspace="{ row }"><span :title="`工作空间 ID：${row.workspaceId}`">{{ row.workspaceName || '名称不可用' }}</span></template>
        <template #platform="{ row }">
          <div class="flex min-w-0 items-center gap-2">
            <Avatar
              class="shrink-0"
              shape="square"
              :size="28"
              :src="
                resolveSocialPlatformLogoUrl(
                  row.platformLogoUrl,
                  assetBase,
                  row.platformKey,
                )
              "
              ><template #icon
                ><Globe
                  class="inline-block align-middle"
                  :size="16" /></template
            ></Avatar>
            <span class="truncate">{{
              row.platformName || row.platformKey
            }}</span>
          </div>
        </template>
        <template #contentTypes="{ row }">
          <Tag v-for="type in row.platformDeclaredContentTypes" :key="type">{{
            ACCOUNT_PUBLISH_CONTENT_LABELS[type] || type
          }}</Tag>
          <span v-if="!row.platformDeclaredContentTypes?.length" class="text-muted-foreground">平台暂未配置</span>
        </template>
        <template #authStatus="{ row }"
          ><Tag
            class="max-w-full truncate align-middle"
            :title="adminAccountAuthLabel(row.authStatus)"
            :color="adminAccountAuthColor(row.authStatus)"
            >{{ adminAccountAuthLabel(row.authStatus) }}</Tag
          ></template
        >
        <template #status="{ row }"
          ><Tag
            :color="
              (row.accountStatus || row.status) === 'active'
                ? 'green'
                : 'default'
            "
            >{{ adminAccountStatusLabel(row.accountStatus || row.status) }}</Tag
          ></template
        >
        <template #updateTime="{ row }">{{
          formatDateTime(row.updateTime || undefined) || '未记录'
        }}</template>
        <template #action="{ row }">
          <div class="flex items-center gap-1">
            <Button size="small" type="link" @click="openDetail(row)"
              >详情</Button
            >
            <Button
              v-if="canEdit"
              size="small"
              type="link"
              @click="runtime.openDetail(row, 'edit')"
              ><template #icon><Pencil :size="14" /></template>编辑</Button
            >
          </div>
        </template>
        <template #empty
          ><div class="py-8 text-sm text-muted-foreground">
            {{ listError ? '未能读取用户账号' : '没有匹配的用户账号' }}
          </div></template
        >
      </AccountGrid>
    </template>
    <PlatformAccountEditorDrawer ref="editor" :runtime="runtime" />
  </section>
</template>
