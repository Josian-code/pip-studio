<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from "vue-router";
import { Page } from "@vben/common-ui";
import { Alert, Avatar, Button, Card, Modal, Space, Tag } from "ant-design-vue";
import { ArrowLeft, Pencil } from "lucide-vue-next";
import { useSocialPlatformCatalogRuntime } from "../model/useSocialPlatformCatalogRuntime";
import { resolveSocialPlatformLogoUrl } from "../lib/social-platform-logo";
import { setSocialPlatformEnabled } from "../api/social-platform.api";
import SocialPlatformDetailPanel from "./SocialPlatformDetailPanel.vue";
import SocialPlatformEditorDrawer from "./SocialPlatformEditorDrawer.vue";
const runtime = useSocialPlatformCatalogRuntime({ detailOnly: true });
const {
  selectedPlatform: platform,
  canRead,
  canEdit,
  canIntegrationEdit,
  permissionReady,
  permissionError,
  platformFormDirty,
  platformEditorLoading,
} = runtime;
const router = useRouter();
const route = useRoute();
const statusLoading = ref(false);
const statusError = ref("");
const panel = ref<InstanceType<typeof SocialPlatformDetailPanel>>();
const logo = computed(() =>
  resolveSocialPlatformLogoUrl(platform.value?.logoUrl, import.meta.env.BASE_URL, platform.value?.platformKey)
);
async function canLeave() {
  if (statusLoading.value || platformEditorLoading.value || panel.value?.saving) return false;
  if (!platformFormDirty.value && !panel.value?.hasUnsavedChanges) return true;
  return new Promise<boolean>((resolve) =>
    Modal.confirm({
      title: "平台配置尚未保存",
      content: "离开将放弃本次修改。",
      okText: "放弃修改",
      cancelText: "继续编辑",
      onOk: () => resolve(true),
      onCancel: () => resolve(false),
    })
  );
}
function changeEnabled() {
  const current = platform.value;
  if (!current || statusLoading.value) return;
  const enabled = current.status !== "active";
  Modal.confirm({
    title: enabled ? "启用平台" : "停用平台",
    content: enabled
      ? "启用后，用户可以添加和维护该平台账号。"
      : "停用后，将关闭新增账号和平台投递入口，已有资料保留。",
    okText: enabled ? "启用" : "停用",
    async onOk() {
      statusError.value = "";
      statusLoading.value = true;
      try {
        runtime.applySavedPlatform(await setSocialPlatformEnabled(current.platformKey, current.version, enabled));
      } catch (error) {
        statusError.value = error instanceof Error ? error.message : "更新状态失败，请重新读取后再试。";
      } finally {
        statusLoading.value = false;
      }
    },
  });
}
onBeforeRouteLeave(canLeave);
onBeforeRouteUpdate(canLeave);
watch(
  () => route.params.platformKey,
  () => {
    runtime.platformEditorOpen.value = false;
    statusError.value = "";
    void runtime.initialize();
  }
);
</script>
<template>
  <Page title="平台详情" description="维护平台资料、支持的内容形式与账号接入方式。">
    <Space class="mb-4">
      <Button @click="router.push({ name: 'SocialPlatformManagement' })">
        <template #icon><ArrowLeft :size="16" /></template>
        返回平台列表
      </Button>
    </Space>
    <p v-if="!permissionReady" role="status">正在加载平台…</p>
    <Alert v-if="permissionError" type="error" show-icon :message="permissionError" />
    <Button v-if="permissionError" class="mt-3" @click="runtime.initialize()">重新读取</Button>
    <Alert
      v-if="permissionReady && !canRead && !permissionError"
      type="warning"
      show-icon
      message="当前账号没有发布平台读取权限。"
    />
    <Card v-if="platform && canRead" :bordered="false">
      <div class="mb-5 flex flex-wrap items-center justify-between gap-4">
        <div class="flex items-center gap-3">
          <Avatar shape="square" :size="48" :src="logo">{{ platform.name.slice(0, 1) }}</Avatar>
          <div>
            <h2 class="text-lg font-semibold">{{ platform.name }}</h2>
            <span class="text-sm text-muted-foreground">{{ platform.platformKey }}</span>
          </div>
          <Tag :color="platform.status === 'active' ? 'green' : 'default'">
            {{ platform.status === "active" ? "已启用" : "已停用" }}
          </Tag>
        </div>
        <Space v-if="canEdit">
          <Button
            :loading="statusLoading"
            :disabled="!!panel?.hasUnsavedChanges || platformFormDirty || platformEditorLoading || !!panel?.saving"
            @click="changeEnabled"
          >
            {{ platform.status === "active" ? "停用平台" : "启用平台" }}
          </Button>
          <Button :disabled="statusLoading" @click="runtime.openPlatformEditor(platform)">
            <template #icon><Pencil :size="14" /></template>
            编辑基本信息
          </Button>
        </Space>
      </div>
      <Alert v-if="statusError" class="mb-4" type="error" show-icon :message="statusError" />
      <SocialPlatformDetailPanel
        ref="panel"
        :key="platform.platformKey"
        :platform="platform"
        :can-edit="canEdit"
        :can-integration-edit="canIntegrationEdit"
        @saved="runtime.applySavedPlatform"
      />
    </Card>
    <SocialPlatformEditorDrawer :runtime="runtime" />
  </Page>
</template>
