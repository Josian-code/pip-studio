<script setup lang="ts">
import type {
  PlatformRule,
  SocialPlatformScene,
} from '../api/social-platform.api';
import { computed, toRef } from 'vue';
import { Alert, Button, Input, Pagination, Select } from 'ant-design-vue';
import { KeyRound, Link2, RefreshCw, Search } from 'lucide-vue-next';
import { usePlatformConnectionBootstrap } from '../model/usePlatformConnectionBootstrap';

const props = defineProps<{
  scene: null | SocialPlatformScene;
  rule: null | PlatformRule;
  canReview: boolean;
  canTestOperate: boolean;
}>();
const runtime = usePlatformConnectionBootstrap(
  toRef(props, 'scene'),
  toRef(props, 'rule'),
);
const {
  workspaceId,
  accountId,
  query,
  accounts,
  page,
  total,
  state,
  pending,
  original,
  secret,
  busy,
  error,
  message,
  job,
  canReject,
  trackingPaused,
} = runtime;
const accountOptions = computed(() =>
  accounts.value.map((value) => ({
    value: value.id,
    label: value.name || value.id,
  })),
);
</script>

<template>
  <section
    v-if="canTestOperate && (rule?.status === 'draft' || original || job)"
    class="grid gap-3 border-t pt-4"
  >
    <h3 class="font-medium">候选规则连接初始化</h3>
    <Alert
      type="info"
      show-icon
      message="仅检查本人有权账号的连接，不授予发布权限。规则创建者及最后编辑者不能执行；后续仍需独立评审和发布联调资格。"
    />
    <div class="grid gap-3 sm:grid-cols-2">
      <Input
        v-model:value="workspaceId"
        :disabled="busy || Boolean(original)"
        placeholder="本人有权 Workspace ID"
        aria-label="本人有权 Workspace ID"
      />
      <Input
        v-model:value="query"
        :disabled="busy || Boolean(original)"
        placeholder="账号名称"
        aria-label="账号名称"
      />
    </div>
    <div class="flex flex-wrap gap-2">
      <Button
        :disabled="busy || Boolean(original)"
        @click="runtime.loadAccounts()"
        ><Search :size="16" /> 查询账号</Button
      >
      <Select
        v-model:value="accountId"
        class="min-w-0 flex-1"
        :options="accountOptions"
        :disabled="busy || Boolean(original)"
        placeholder="选择账号"
      />
      <Button :disabled="busy || !accountId" @click="runtime.reloadState"
        ><RefreshCw :size="16" /> 读取账号证据</Button
      >
    </div>
    <Pagination
      :current="page"
      :total="total"
      :page-size="20"
      :show-size-changer="false"
      :disabled="busy || Boolean(original)"
      @change="runtime.loadAccounts"
    />
    <div v-if="state" class="flex flex-wrap items-center gap-3 text-sm">
      <span>账号：{{ state.account.externalAccountId }}</span>
      <span>{{
        state.credentialCurrentlyValid ? '当前凭据检查有效' : '尚无有效凭据检查'
      }}</span>
      <Button
        :disabled="busy || Boolean(original)"
        @click="runtime.prepare('credential')"
        ><KeyRound :size="16" /> 配置凭据</Button
      >
      <Button
        :disabled="
          busy || Boolean(original) || !state.credential.canReadEncrypted
        "
        @click="runtime.prepare('connection')"
        ><Link2 :size="16" /> 准备连接检查</Button
      >
    </div>
    <Button v-if="original && !pending" :loading="busy" @click="runtime.recover"
      >核对原操作</Button
    >
    <div v-if="pending && original" class="grid gap-3">
      <div class="break-all text-sm">
        原规则：{{ pending.target?.ruleBundleId || original.ruleId }}；账号：{{
          original.accountId
        }}；确认截止：{{ pending.expiresAt || pending.confirmationExpiresAt }}
      </div>
      <Alert
        v-if="pending.target?.bootstrapValidUntil"
        type="info"
        show-icon
        :message="`候选连接截止：${pending.target.bootstrapValidUntil} UTC；只允许连接检查。`"
      />
      <Input.Password
        v-if="original.kind === 'credential'"
        v-model:value="secret"
        :maxlength="4096"
        :disabled="busy"
        autocomplete="new-password"
        placeholder="本次 Secret"
        aria-label="本次 Secret"
      />
      <Button :loading="busy" @click="runtime.submit">{{
        original.kind === 'credential' ? '确认保存凭据' : '确认检查连接'
      }}</Button>
      <div class="flex flex-wrap gap-2">
        <Button :disabled="busy" @click="runtime.recover"
          ><RefreshCw :size="16" /> 核对原操作</Button
        >
        <Button v-if="canReject" danger :disabled="busy" @click="runtime.reject"
          >取消本次操作</Button
        >
      </div>
    </div>
    <div
      v-if="job"
      class="flex flex-wrap items-center gap-3 text-sm"
      role="status"
    >
      <span class="break-all"
        >原连接任务 {{ job.jobId }}：{{ job.status }}</span
      >
      <Button
        v-if="trackingPaused"
        :disabled="busy"
        @click="runtime.resumeTracking"
        ><RefreshCw :size="16" /> 继续读取结果</Button
      >
    </div>
    <Alert v-if="error" type="warning" show-icon :message="error" />
    <Alert v-if="message" type="info" show-icon :message="message" />
  </section>
</template>
