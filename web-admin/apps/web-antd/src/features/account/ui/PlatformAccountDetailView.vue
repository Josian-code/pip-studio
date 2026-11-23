<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import {
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
  useRoute,
  useRouter,
} from 'vue-router';

import { Page } from '@vben/common-ui';
import { formatDateTime } from '@vben/utils';
import {
  Alert,
  Avatar,
  Button,
  Card,
  Descriptions,
  DescriptionsItem,
  TabPane,
  Tabs,
  Tag,
} from 'ant-design-vue';
import { ArrowLeft, Globe, Pencil } from 'lucide-vue-next';

import {
  ACCOUNT_PUBLISH_CONTENT_LABELS,
  AccountPublishAdminPanel,
} from '#/features/publish';

import {
  adminAccountAuthColor,
  adminAccountAuthLabel,
  adminAccountStatusLabel,
} from '../config/platform-account-admin.constant';
import { resolveSocialPlatformLogoUrl } from '../lib/social-platform-logo';
import { usePlatformAccountAdminRuntime } from '../model/usePlatformAccountAdminRuntime';
import AccountConnectionReadOnlyPanel from './AccountConnectionReadOnlyPanel.vue';
import AccountPreferencesPanel from './AccountPreferencesPanel.vue';
import PlatformAccountAvatar from './PlatformAccountAvatar.vue';
import { accountProfileDraft } from '../lib/account-preferences-form';
import PlatformAccountEditorDrawer from './PlatformAccountEditorDrawer.vue';

const route = useRoute();
const router = useRouter();
const runtime = usePlatformAccountAdminRuntime('', '', { detailOnly: true });
const {
  canRead,
  canEdit,
  permissionReady,
  permissionError,
  detail,
  detailMode,
  detailTab,
  detailLoading,
  detailError,
  success,
} = runtime;
const editor = ref<InstanceType<typeof PlatformAccountEditorDrawer>>();
const assetBase = import.meta.env.BASE_URL;
const profile = computed(() => accountProfileDraft(detail.value?.profile));

function returnToList() {
  void router.push({
    name: 'SocialPlatformAccounts',
    query: {
      platformKey:
        typeof route.query.platformKey === 'string'
          ? route.query.platformKey
          : undefined,
      workspaceId:
        typeof route.query.workspaceId === 'string'
          ? route.query.workspaceId
          : undefined,
    },
  });
}
watch(
  [canRead, () => route.params.workspaceId, () => route.params.accountId],
  () => {
    if (!canRead.value || route.name !== 'SocialPlatformAccountDetail') return;
    success.value = '';
    void runtime.openDetail({
      workspaceId:
        typeof route.params.workspaceId === 'string'
          ? route.params.workspaceId
          : '',
      id:
        typeof route.params.accountId === 'string'
          ? route.params.accountId
          : '',
    });
  },
  { immediate: true },
);
onBeforeRouteLeave(() => editor.value?.canLeave() ?? true);
onBeforeRouteUpdate(() => editor.value?.canLeave() ?? true);
</script>
<template>
  <Page title="账号详情" content-class="min-w-0">
    <Button class="mb-4" @click="returnToList"
      ><template #icon><ArrowLeft :size="16" /></template>返回账号列表</Button
    >
    <p v-if="!permissionReady" role="status">正在读取账号管理权限…</p>
    <Alert
      v-if="permissionError"
      class="mb-4"
      type="error"
      show-icon
      :message="permissionError"
    />
    <Button v-if="permissionError" @click="runtime.initialize()"
      >重新读取权限</Button
    >
    <Alert
      v-if="permissionReady && !canRead && !permissionError"
      type="warning"
      show-icon
      message="当前账号没有用户账号读取权限。"
    />
    <template v-if="canRead">
      <Alert
        v-if="success"
        class="mb-4"
        type="success"
        show-icon
        :message="success"
        closable
        @close="success = ''"
      />
      <template v-if="detailMode === 'view'">
        <p v-if="detailLoading" role="status">正在读取账号详情…</p>
        <Alert
          v-if="detailError"
          class="mb-4"
          type="error"
          show-icon
          :message="detailError"
        />
        <Button
          v-if="detailError && !detailLoading"
          @click="runtime.reloadDetail()"
          >重新读取详情</Button
        >
      </template>
      <Card v-if="detail" :bordered="false">
        <div class="mb-5 flex flex-wrap items-center justify-between gap-4">
          <div class="flex min-w-0 items-center gap-3">
            <PlatformAccountAvatar :src="detail.avatarUrl" :size="56" />
            <div class="min-w-0">
              <div class="flex flex-wrap items-center gap-3">
                <h2 class="m-0 break-words text-lg font-semibold">
                  {{ detail.name }}
                </h2>
                <Tag :color="adminAccountAuthColor(detail.authStatus)">{{
                  adminAccountAuthLabel(detail.authStatus)
                }}</Tag>
              </div>
              <div
                class="mt-2 flex flex-wrap items-center gap-2 text-sm text-muted-foreground"
              >
                <Avatar
                  shape="square"
                  :size="20"
                  :src="
                    resolveSocialPlatformLogoUrl(
                      detail.platformLogoUrl,
                      assetBase,
                      detail.platformKey,
                    )
                  "
                  ><template #icon
                    ><Globe
                      class="inline-block align-middle"
                      :size="14" /></template
                ></Avatar>
                <span>{{ detail.platformName || detail.platformKey }}</span>
                <span>·</span
                ><span :title="`工作空间 ID：${detail.workspaceId}`">所属工作空间：{{
                  detail.workspaceName || '工作空间名称不可用'
                }}</span>
              </div>
            </div>
          </div>
          <Button
            v-if="canEdit"
            type="primary"
            @click="runtime.openDetail(detail, 'edit')"
            ><template #icon><Pencil :size="14" /></template>编辑账号</Button
          >
        </div>
        <Tabs v-model:active-key="detailTab">
          <TabPane key="basic" tab="基本信息">
            <h3 class="mb-4 text-base font-semibold">账号资料</h3>
            <Descriptions :column="{ xs: 1, md: 2 }" class="mb-4">
              <DescriptionsItem v-if="detail.authorName" label="默认署名">{{
                detail.authorName
              }}</DescriptionsItem>
              <DescriptionsItem label="支持内容形式"
                ><Tag
                  v-for="type in detail.platformDeclaredContentTypes"
                  :key="type"
                  >{{ ACCOUNT_PUBLISH_CONTENT_LABELS[type] || type }}</Tag
                ><span v-if="!detail.platformDeclaredContentTypes?.length"
                  >平台尚未配置</span
                ></DescriptionsItem
              >
              <DescriptionsItem
                v-if="
                  detail.externalAccountId &&
                  detail.externalAccountId !== detail.name
                "
                label="平台账号标识"
                >{{ detail.externalAccountId }}</DescriptionsItem
              >
              <DescriptionsItem v-if="detail.accountUrl" label="账号主页"
                ><span class="break-all">{{
                  detail.accountUrl
                }}</span></DescriptionsItem
              >
              <DescriptionsItem
                v-if="detail.accountStatus && detail.accountStatus !== 'active'"
                label="账号状态"
                >{{
                  adminAccountStatusLabel(detail.accountStatus)
                }}</DescriptionsItem
              >
              <DescriptionsItem v-if="detail.createTime" label="创建时间">{{
                formatDateTime(detail.createTime)
              }}</DescriptionsItem>
              <DescriptionsItem v-if="detail.updateTime" label="更新时间">{{
                formatDateTime(detail.updateTime)
              }}</DescriptionsItem>
            </Descriptions>
            <AccountConnectionReadOnlyPanel
              :parameters="detail.connectionParameters"
              :connection="detail.connection"
            />
          </TabPane>
          <TabPane key="profile" tab="账号画像">
            <AccountPreferencesPanel
              :profile="profile"
              :platform-key="detail.platformKey"
              :platform-defaults="detail.profile?.platformContentDefaults"
              :types="detail.platformDeclaredContentTypes || []"
            />
          </TabPane>
          <TabPane key="publish" tab="作品发布">
            <AccountPublishAdminPanel
              v-if="detailTab === 'publish'"
              :key="`${detail.workspaceId}:${detail.id}`"
              :workspace-id="detail.workspaceId"
              :account-id="detail.id"
              :statistics="detail.publishStatistics"
            />
          </TabPane>
        </Tabs>
      </Card>
    </template>
    <PlatformAccountEditorDrawer ref="editor" :runtime="runtime" />
  </Page>
</template>
