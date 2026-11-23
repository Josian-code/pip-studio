<script setup lang="ts">
import type { usePlatformAccountAdminRuntime } from '../model/usePlatformAccountAdminRuntime';
import { computed, ref } from 'vue';
import {
  Alert,
  Button,
  Collapse,
  CollapsePanel,
  Drawer,
  Form,
  FormItem,
  Input,
  Modal,
  Space,
  TabPane,
  Tabs,
} from 'ant-design-vue';
import { Upload } from 'lucide-vue-next';
import { accountProfileDraft } from '../lib/account-preferences-form';
import AccountConnectionReadOnlyPanel from './AccountConnectionReadOnlyPanel.vue';
import AccountPreferencesPanel from './AccountPreferencesPanel.vue';
import PlatformAccountAvatar from './PlatformAccountAvatar.vue';

const { runtime } = defineProps<{
  runtime: ReturnType<typeof usePlatformAccountAdminRuntime>;
}>();
const {
  detailOpen,
  detailMode,
  detailTab,
  detail,
  detailLoading,
  detailError,
  saving,
  uploading,
  form,
  hasUnsavedChanges,
  reviewRequired,
} = runtime;
const fileInput = ref<HTMLInputElement>();
const latestProfile = computed(() =>
  accountProfileDraft(detail.value?.profile),
);
const busy = computed(() => saving.value || uploading.value);
function canLeave(): boolean | Promise<boolean> {
  if (busy.value) return false;
  if (!hasUnsavedChanges.value) return true;
  return new Promise((resolve) =>
    Modal.confirm({
      title: '账号修改尚未保存',
      content: '离开将放弃本次基本信息、画像和创作偏好的修改。',
      okText: '放弃修改',
      cancelText: '继续编辑',
      onOk: () => resolve(true),
      onCancel: () => resolve(false),
    }),
  );
}
async function close() {
  if (await canLeave()) runtime.cancelEdit();
}
function upload(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (file) void runtime.uploadAvatar(file);
}
defineExpose({ canLeave });
</script>
<template>
  <Drawer
    :open="detailOpen && detailMode === 'edit'"
    title="编辑账号"
    width="min(960px, 100vw)"
    destroy-on-close
    :closable="!busy"
    :mask-closable="!busy"
    :keyboard="!busy"
    @close="close"
  >
    <template #extra
      ><Space
        ><Button :disabled="busy" @click="close">取消</Button
        ><Button
          type="primary"
          :loading="saving"
          :disabled="!detail || detailLoading || reviewRequired || uploading"
          @click="runtime.submit()"
          >保存</Button
        ></Space
      ></template
    >
    <p v-if="detailLoading" role="status">正在读取账号资料…</p>
    <Alert
      v-if="detailError"
      class="mb-4"
      type="error"
      show-icon
      :message="detailError"
    />
    <Button
      v-if="detailError && !detailLoading && !busy"
      class="mb-4"
      @click="runtime.reloadDetail()"
      >读取最新资料，保留草稿</Button
    >
    <template v-if="detail">
      <div
        class="mb-5 flex flex-wrap items-center gap-2 text-sm text-muted-foreground"
      >
        <span>{{ detail.platformName || detail.platformKey }}</span
        ><span>·</span
        ><span>所属工作空间：{{ detail.workspaceName || '工作空间名称不可用' }}</span>
      </div>
      <Alert
        v-if="reviewRequired"
        class="mb-4"
        type="warning"
        show-icon
        message="账号已被更新，本次输入已保留。请核对最新资料后再保存。"
      />
      <Collapse v-if="reviewRequired" class="mb-4">
        <CollapsePanel key="latest" header="查看最新资料与创作偏好">
          <div class="mb-4 flex items-center gap-3">
            <PlatformAccountAvatar :src="detail.avatarUrl" /><span
              >{{ detail.name }} · {{ detail.authorName }}</span
            >
          </div>
          <AccountPreferencesPanel
            :profile="latestProfile"
            :platform-key="detail.platformKey"
            :platform-defaults="detail.profile?.platformContentDefaults"
            :types="detail.platformDeclaredContentTypes || []"
          />
        </CollapsePanel>
      </Collapse>
      <Button
        v-if="reviewRequired"
        class="mb-4"
        @click="runtime.confirmLatestVersion()"
        >已核对，采用当前版本</Button
      >
      <Form
        name="admin-account-record"
        :model="form"
        layout="vertical"
        :disabled="busy || detailLoading"
        @finish="runtime.submit()"
      >
        <Tabs v-model:active-key="detailTab">
          <TabPane key="basic" tab="基本信息">
            <div class="mb-6 flex items-center gap-4">
              <PlatformAccountAvatar :src="form.avatarUrl" :size="72" />
              <div class="grid gap-2">
                <div class="flex gap-2">
                  <Button
                    :loading="uploading"
                    :disabled="busy"
                    @click="fileInput?.click()"
                    ><template #icon><Upload :size="14" /></template
                    >{{ form.avatarUrl ? '更换头像' : '上传头像' }}</Button
                  >
                  <Button
                    v-if="form.avatarUrl"
                    type="text"
                    :disabled="busy"
                    @click="form.avatarUrl = ''"
                    >移除头像</Button
                  >
                </div>
                <span class="text-xs text-muted-foreground"
                  >PNG、JPEG、GIF，不超过 2 MiB；保存后生效</span
                >
              </div>
              <input
                v-show="false"
                ref="fileInput"
                type="file"
                accept="image/png,image/jpeg,image/gif"
                aria-label="选择账号头像"
                :disabled="busy"
                @change="upload"
              />
            </div>
            <div class="grid items-start gap-x-5 sm:grid-cols-2">
              <FormItem name="name" label="账号名称" required
                ><Input
                  v-model:value="form.name"
                  :maxlength="255"
                  placeholder="便于识别和选择账号的名称"
              /></FormItem>
              <FormItem name="authorName" label="默认署名"
                ><Input
                  v-model:value="form.authorName"
                  :maxlength="128"
                  placeholder="选填，用于创作作品署名"
              /></FormItem>
            </div>
            <AccountConnectionReadOnlyPanel
              :parameters="detail.connectionParameters"
              :connection="detail.connection"
            />
          </TabPane>
          <TabPane key="profile" tab="账号画像">
            <AccountPreferencesPanel
              v-if="detail.profile"
              :profile="form.profile"
              :platform-key="detail.platformKey"
              :platform-defaults="detail.profile.platformContentDefaults"
              :types="detail.platformDeclaredContentTypes || []"
              editable
              :disabled="busy"
            />
            <Alert
              v-else
              type="warning"
              message="画像未能读取，请重新读取账号后编辑。"
            />
          </TabPane>
        </Tabs>
      </Form>
    </template>
  </Drawer>
</template>
