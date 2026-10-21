<script setup lang="ts">
import type { SocialPlatform } from "../api/social-platform.api";
import { Alert, Button, Collapse, CollapsePanel, Descriptions, Modal, TabPane, Tabs, Tooltip } from "ant-design-vue";
import { computed, ref } from "vue";
import { ACCOUNT_PUBLISH_CONTENT_LABELS } from "#/features/publish";
import { usePlatformConfigurationRuntime } from "../model/usePlatformConfigurationRuntime";
import PlatformConnectionConfigEditor from "./PlatformConnectionConfigEditor.vue";
import PlatformContentDefaultsEditor from "./PlatformContentDefaultsEditor.vue";
import { CircleHelp } from "lucide-vue-next";
import { connectionHelpUrl } from "../lib/platform-connection-config";
const props = defineProps<{ platform: SocialPlatform; canEdit: boolean; canIntegrationEdit: boolean }>();
const emit = defineEmits<{ saved: [platform: SocialPlatform] }>();
const activeTab = ref("basic");
const runtime = usePlatformConfigurationRuntime(
  computed(() => props.platform),
  computed(() => props.canEdit),
  computed(() => props.canIntegrationEdit),
  (value) => emit("saved", value)
);
const {
  connectionConfig,
  connectionError,
  connectionSuccess,
  connectionSaving,
  connectionReviewRequired,
  content,
  contentError,
  contentSuccess,
  contentSaving,
  contentReviewRequired,
  reloadLoading,
  reloadError,
  saving,
  hasUnsavedChanges,
} = runtime;
const definitionChanged = computed(
  () => JSON.stringify(props.platform.connectionConfig) !== JSON.stringify(connectionConfig.value)
);
function confirmConnectionSave() {
  if (!definitionChanged.value) {
    void runtime.saveConnection();
    return;
  }
  Modal.confirm({
    title: "保存对接配置",
    content: "操作指引会同步到用户配置页。参数或连接方式发生变化时，已有账号将在下次配置时提示核对。",
    okText: "确认保存",
    onOk: () => runtime.saveConnection(),
  });
}
function confirmContentSave() {
  const removed = (props.platform.declaredContentTypes || []).filter((type) => !content.types.includes(type));
  if (!removed.length) {
    void runtime.saveContent();
    return;
  }
  Modal.confirm({
    title: "核对登记类型调整",
    content: `将移除：${removed.map((type) => ACCOUNT_PUBLISH_CONTENT_LABELS[type] || type).join("、")}。账号原画像和默认仍保留；如仍有发布场景使用该类型，服务端会提示处理。`,
    okText: "确认保存内容配置",
    onOk: () => runtime.saveContent(),
  });
}

defineExpose({ hasUnsavedChanges, saving, discardChanges: runtime.discardChanges });
</script>
<template>
  <Tabs v-model:active-key="activeTab">
    <TabPane key="basic" tab="基本信息">
      <Descriptions :column="{ xs: 1, md: 2 }" size="small" bordered>
        <Descriptions.Item label="平台名称">{{ platform.name }}</Descriptions.Item>
        <Descriptions.Item label="平台标识">{{ platform.platformKey }}</Descriptions.Item>
        <Descriptions.Item label="官网">
          <a v-if="connectionHelpUrl(platform.officialSite)" :href="connectionHelpUrl(platform.officialSite)" target="_blank" rel="noopener noreferrer">{{ platform.officialSite }}</a>
          <span v-else class="text-muted-foreground">待补充</span>
        </Descriptions.Item>
        <Descriptions.Item v-if="platform.documentationUrl" label="开发文档">
          <a v-if="connectionHelpUrl(platform.documentationUrl)" :href="connectionHelpUrl(platform.documentationUrl)" target="_blank" rel="noopener noreferrer">{{ platform.documentationUrl }}</a>
          <span v-else>{{ platform.documentationUrl }}</span>
        </Descriptions.Item>
        <Descriptions.Item label="服务区域">{{ platform.serviceRegion || "待补充" }}</Descriptions.Item>
        <Descriptions.Item label="目录排序">{{ platform.sortOrder ?? 0 }}</Descriptions.Item>
        <Descriptions.Item v-if="platform.description" label="平台说明" :span="2">
          <span class="whitespace-pre-wrap">{{ platform.description }}</span>
        </Descriptions.Item>
      </Descriptions>
      <h3 class="mb-4 mt-6 flex items-center gap-2 text-base font-semibold">支持的内容形式
        <Tooltip title="勾选后提供初始创作规格，可修改或恢复。优先使用本次创作要求，其次账号设置，再使用平台默认值。留空时恢复初始值；这些值不是平台发布限制。">
          <button type="button" aria-label="内容形式说明" class="inline-flex text-muted-foreground"><CircleHelp :size="15" /></button>
        </Tooltip>
      </h3>
      <PlatformContentDefaultsEditor v-model:value="content.defaults" v-model:types="content.types" :disabled="!canEdit || saving" />
      <Collapse v-if="contentReviewRequired" class="mt-4">
        <CollapsePanel key="diff" header="核对内容配置">
          <div class="grid gap-4 md:grid-cols-2">
            <pre class="max-h-72 overflow-auto whitespace-pre-wrap break-all text-xs">{{
              JSON.stringify({ types: platform.declaredContentTypes, defaults: platform.contentDefaults }, null, 2)
            }}</pre>
            <pre class="max-h-72 overflow-auto whitespace-pre-wrap break-all text-xs">{{
              JSON.stringify({ types: content.types, defaults: content.defaults }, null, 2)
            }}</pre>
          </div>
        </CollapsePanel>
      </Collapse>
      <Alert
        v-if="contentReviewRequired"
        class="mt-4"
        type="warning"
        show-icon
        message="内容配置已被更新，请核对后再保存。"
      />
      <Button v-if="contentReviewRequired" class="mt-3" @click="runtime.confirmLatest('content')">
        已核对，保留本次修改
      </Button>
      <Button
        v-if="canEdit"
        class="mt-4"
        type="primary"
        :loading="contentSaving"
        :disabled="saving || contentReviewRequired"
        @click="confirmContentSave"
      >
        保存内容配置
      </Button>
      <Alert v-if="contentError" class="mt-4" type="error" show-icon :message="contentError" />
      <Alert v-if="contentSuccess" class="mt-4" type="success" show-icon :message="contentSuccess" />
    </TabPane>
    <TabPane key="connection" tab="对接配置">
      <PlatformConnectionConfigEditor
        v-model:value="connectionConfig"
        :platform-key="platform.platformKey"
        :disabled="!canEdit || !canIntegrationEdit || saving"
      />
      <Collapse v-if="connectionReviewRequired" class="mt-4">
        <CollapsePanel key="diff" header="核对当前定义与本次修改">
          <div class="grid gap-4 md:grid-cols-2">
            <pre class="max-h-72 overflow-auto whitespace-pre-wrap break-all text-xs">{{
              JSON.stringify(platform.connectionConfig, null, 2)
            }}</pre>
            <pre class="max-h-72 overflow-auto whitespace-pre-wrap break-all text-xs">{{
              JSON.stringify(connectionConfig, null, 2)
            }}</pre>
          </div>
        </CollapsePanel>
      </Collapse>
      <Alert
        v-if="connectionReviewRequired"
        class="mt-4"
        type="warning"
        show-icon
        message="对接配置已被更新，草稿已保留，请核对后再保存。"
      />
      <Button v-if="connectionReviewRequired" class="mt-3" @click="runtime.confirmLatest('connection')">
        已核对，保留本次修改
      </Button>
      <div v-if="canEdit && canIntegrationEdit" class="mt-6 grid max-w-screen-xl border-t border-border pt-5 md:grid-cols-[128px_minmax(0,1fr)] md:gap-6">
        <div class="md:col-start-2">
          <Button
            type="primary"
            :loading="connectionSaving"
            :disabled="saving || connectionReviewRequired"
            @click="confirmConnectionSave"
          >
            保存对接配置
          </Button>
        </div>
      </div>
      <Alert v-if="connectionError" class="mt-4" type="error" show-icon :message="connectionError" />
      <Alert v-if="connectionSuccess" class="mt-4" type="success" show-icon :message="connectionSuccess" />
    </TabPane>

  </Tabs>
  <Alert v-if="reloadError" class="mt-4" type="error" show-icon :message="reloadError" />
  <Button
    v-if="connectionError || contentError || reloadError"
    class="mt-4"
    :loading="reloadLoading"
    :disabled="saving"
    @click="runtime.reloadLatest()"
  >
    读取最新配置，保留本次草稿
  </Button>
</template>
