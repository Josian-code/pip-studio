<script setup lang="ts">
import type { VbenFormSchema } from "#/adapter/form";
import type { VxeTableGridOptions } from "#/adapter/vxe-table";
import type { SocialPlatform } from "../api/social-platform.api";
import { useVbenVxeGrid } from "#/adapter/vxe-table";
import { Page } from "@vben/common-ui";
import { Alert, Avatar, Button, Modal, Space, Tag } from "ant-design-vue";
import { Pencil, Plus } from "lucide-vue-next";
import { computed, watch } from "vue";
import { onBeforeRouteLeave, useRoute, useRouter } from "vue-router";
import { ACCOUNT_PUBLISH_CONTENT_LABELS } from "#/features/publish";
import { useSocialPlatformCatalogRuntime } from "../model/useSocialPlatformCatalogRuntime";
import { resolveSocialPlatformLogoUrl } from "../lib/social-platform-logo";
import { platformConnectionLabels } from "../lib/platform-connection-summary";
import SocialPlatformEditorDrawer from "./SocialPlatformEditorDrawer.vue";
const runtime = useSocialPlatformCatalogRuntime();
const {
  canRead,
  canEdit,
  permissionReady,
  permissionError,
  records,
  total,
  page,
  pageSize,
  searchText,
  statusFilter,
  contentTypeFilter,
  catalogLoading,
  catalogError,
  platformFormDirty,
  platformEditorLoading,
} = runtime;
const route = useRoute();
const router = useRouter();
const platformColumns = computed<VxeTableGridOptions<SocialPlatform>["columns"]>(() =>
  [
    { field: "name", title: "平台", minWidth: 220, slots: { default: "platform" } },
    { field: "platformKey", title: "平台标识", minWidth: 170, slots: { default: "platformKey" } },
    { field: "serviceRegion", title: "服务区域", minWidth: 120 },
    { field: "connectionConfig", title: "对接方式", minWidth: 180, slots: { default: "connection" } },
    { field: "declaredContentTypes", title: "支持内容", minWidth: 180, slots: { default: "contentTypes" } },
    { field: "status", title: "状态", minWidth: 100, slots: { default: "status" } },
    { field: "action", title: "操作", width: 130, fixed: "right" as const, slots: { default: "action" } },
  ].map((column) => ({ ...column, align: "left" }))
);
function openDetail(platformKey: string) {
  void router.push({ name: "SocialPlatformDetail", params: { platformKey } });
}
onBeforeRouteLeave(() => {
  if (platformEditorLoading.value) return false;
  if (!platformFormDirty.value) return true;
  return new Promise<boolean>((resolve) =>
    Modal.confirm({
      title: "平台资料尚未保存",
      content: "离开将放弃本次修改。",
      okText: "放弃修改",
      cancelText: "继续编辑",
      onOk: () => resolve(true),
      onCancel: () => resolve(false),
    })
  );
});
type CatalogFilters = {
  query?: string;
  status?: string;
  contentType?: typeof contentTypeFilter.value;
};
const catalogFormSchema: VbenFormSchema[] = [
  {
    fieldName: "query",
    label: "搜索平台",
    defaultValue: typeof route.query.platformKey === "string" ? route.query.platformKey : "",
    component: "Input",
    componentProps: { allowClear: true, placeholder: "平台名称或标识" },
  },
  ...[
    {
      fieldName: "status",
      label: "平台状态",
      options: [
        { label: "已启用", value: "active" },
        { label: "已停用", value: "disabled" },
      ],
    },
    {
      fieldName: "contentType",
      label: "内容形式",
      options: ["article", "image", "video", "audio"].map((value) => ({
        value,
        label: ACCOUNT_PUBLISH_CONTENT_LABELS[value],
      })),
    },
  ].map(({ fieldName, label, options }) => ({
    fieldName,
    label,
    component: "Select" as const,
    componentProps: { allowClear: true, placeholder: "请选择", options },
  })),
];
const [PlatformGrid, platformGridApi] = useVbenVxeGrid<SocialPlatform>({
  formOptions: {
    collapsed: true,
    schema: catalogFormSchema,
    showCollapseButton: true,
    submitOnEnter: true,
    handleSubmit: (values) => queryCatalog(1, pageSize.value, values as CatalogFilters),
    handleReset: async () => {
      if (platformEditorLoading.value || platformFormDirty.value) return;
      await platformGridApi.formApi.resetForm();
      await queryCatalog(1, pageSize.value, {}, true);
    },
  },
  gridOptions: {
    columns: platformColumns.value,
    height: "auto",
    headerAlign: "left",
    keepSource: true,
    proxyConfig: { enabled: false },
    pagerConfig: {
      currentPage: page.value,
      pageSize: pageSize.value,
      pageSizes: [10, 20, 30, 50, 100],
      total: total.value,
    },
    cellConfig: { height: 78 },
    rowConfig: { keyField: "platformKey" },
    toolbarConfig: {
      custom: true,
      export: false,
      refresh: { queryMethod: () => queryCatalog() },
      search: true,
      zoom: true,
    },
    virtualYConfig: { scrollToTopOnChange: true },
  },
  gridEvents: {
    pageChange: ({ currentPage, pageSize: size }: { currentPage: number; pageSize: number }) => {
      void queryCatalog(currentPage, size);
    },
  },
});

/** 复用目录运行时，查询前保留现有未保存修改确认。 */
async function queryCatalog(nextPage = page.value, size = pageSize.value, filters?: CatalogFilters, confirmed = false) {
  if (!confirmed && (platformEditorLoading.value || platformFormDirty.value)) {
    platformGridApi.setGridOptions({ pagerConfig: { currentPage: page.value, pageSize: pageSize.value } });
    return;
  }
  if (filters) {
    searchText.value = filters.query || "";
    statusFilter.value = filters.status || "";
    contentTypeFilter.value = filters.contentType || "";
  }
  runtime.clearSelectedPlatform();
  await runtime.loadCatalog(nextPage, size);
}

watch(
  [records, total, page, pageSize, catalogLoading, platformColumns],
  () => {
    platformGridApi.setGridOptions({
      data: records.value,
      loading: catalogLoading.value,
      columns: platformColumns.value,
      pagerConfig: { currentPage: page.value, pageSize: pageSize.value, total: total.value },
    });
  },
  { immediate: true }
);
watch(searchText, (query) => {
  void platformGridApi.formApi.setValues?.({ query });
});

const importMetaBase = import.meta.env.BASE_URL;
</script>
<template>
  <Page auto-content-height title="社交平台管理" description="维护发布平台的基本信息、对接方式和支持内容。">
    <Alert v-if="permissionError" type="error" show-icon :message="permissionError" />
    <Button v-if="permissionError" @click="runtime.initialize()">重试</Button>
    <p v-if="!permissionReady" role="status">正在读取管理权限…</p>
    <Alert v-else-if="!canRead && !permissionError" type="warning" show-icon message="当前账号没有发布平台读取权限。" />
    <div v-if="canRead" class="flex h-full min-w-0 flex-col">
      <Alert v-if="catalogError" class="mb-4" type="error" show-icon :message="catalogError" />
      <PlatformGrid class="min-h-96 flex-1" table-title="平台列表">
        <template #toolbar-tools>
          <Button v-if="canEdit" type="primary" @click="runtime.openPlatformEditor()">
            <template #icon><Plus :size="16" /></template>
            新增平台
          </Button>
        </template>
        <template #platform="{ row }">
          <div class="flex min-w-0 items-center gap-3">
            <Avatar
              class="shrink-0"
              shape="square"
              :size="36"
              :src="resolveSocialPlatformLogoUrl(row.logoUrl, importMetaBase, row.platformKey)"
            >
              {{ row.name?.slice(0, 1) }}
            </Avatar>
            <Button class="h-auto min-w-0 max-w-full p-0 text-left" type="link" @click="openDetail(row.platformKey)">
              <span class="block truncate font-medium">{{ row.name }}</span>
            </Button>
          </div>
        </template>
        <template #platformKey="{ row }">
          <span class="font-mono text-sm text-muted-foreground">{{ row.platformKey }}</span>
        </template>
        <template #connection="{ row }">
          <Tag v-for="label in platformConnectionLabels(row.connectionConfig)" :key="label">{{ label }}</Tag>
          <span v-if="!row.connectionConfig?.methods?.length" class="text-muted-foreground">未配置</span>
        </template>
        <template #contentTypes="{ row }">
          <Tag v-for="type in row.declaredContentTypes" :key="type">
            {{ ACCOUNT_PUBLISH_CONTENT_LABELS[type] || type }}
          </Tag>
          <span v-if="!row.declaredContentTypes?.length" class="text-muted-foreground">未配置</span>
        </template>
        <template #status="{ row }">
          <Tag :color="row.status === 'active' ? 'green' : 'default'">
            {{ row.status === "active" ? "已启用" : "已停用" }}
          </Tag>
        </template>
        <template #action="{ row }">
          <Space :size="4">
            <Button size="small" type="link" @click="openDetail(row.platformKey)">详情</Button>
            <Button v-if="canEdit" size="small" type="link" @click="runtime.openPlatformEditor(row)">
              <template #icon><Pencil :size="14" /></template>
              编辑
            </Button>
          </Space>
        </template>
        <template #empty><div class="py-8 text-sm text-muted-foreground">当前筛选没有平台</div></template>
      </PlatformGrid>
    </div>
    <SocialPlatformEditorDrawer :runtime="runtime" />
  </Page>
</template>
