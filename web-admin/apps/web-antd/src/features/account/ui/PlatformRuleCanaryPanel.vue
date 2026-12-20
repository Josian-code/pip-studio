<script setup lang="ts">
import type { PlatformRule, SocialPlatformScene } from '../api/social-platform.api';

import { toRef } from 'vue';
import { Alert, Button, Checkbox, Input, Modal } from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';

import { usePlatformRuleCanaryRuntime } from '../model/usePlatformRuleCanaryRuntime';

const props = defineProps<{
  scene: null | SocialPlatformScene;
  rule: null | PlatformRule;
  canRead: boolean;
  canApprove: boolean;
  onChanged: () => void;
}>();
const state = usePlatformRuleCanaryRuntime(
  toRef(props, 'scene'), toRef(props, 'rule'),
  toRef(props, 'canRead'), toRef(props, 'canApprove'), props.onChanged,
);

function confirmApproval() {
  Modal.confirm({
    title: '批准单账号灰度',
    content: '只向原验证的一个 Workspace 和账号开放当前规则。请独立核对应用身份、真实字段媒体、异常与 Worker 实例覆盖。证据到期或账号变化会停止该账号的新提交，不会自动扩大为全量生效。',
    okText: '确认批准',
    cancelText: '返回核对',
    onOk: async () => { await state.submit(); },
  });
}

function confirmRevoke() {
  Modal.confirm({
    title: '撤销当前灰度',
    content: '撤销后新准备、确认和外部提交都会复核并停止使用本规则；已向第三方提交的尝试和回执不会删除。',
    okText: '确认撤销',
    okType: 'danger',
    cancelText: '返回',
    onOk: async () => { await state.revoke(); },
  });
}
</script>

<template>
  <section class="min-w-0 space-y-4">
    <Alert
      type="info"
      show-icon
      message="灰度只覆盖原验证的单个账号。没有账号、应用与执行器证据的场景仍不可普通投递。"
    />
    <div class="flex flex-wrap items-center gap-3">
      <span class="text-sm">当前灰度规则 {{ scene?.canaryRuleBundleId || '无' }}</span>
      <Button :disabled="!canRead || !scene" :loading="state.loading.value" @click="state.loadCurrent()">
        <template #icon><RefreshCw :size="16" /></template>
        刷新受众
      </Button>
    </div>
    <Alert v-if="state.error.value" type="error" show-icon :message="state.error.value" />
    <div v-if="state.current.value" class="space-y-3 border-t border-border pt-4">
      <p class="break-all text-sm">
        灰度 {{ state.current.value.id }} · Workspace {{ state.current.value.workspaceId }}
        · 账号 {{ state.current.value.platformAccountId }} · 规则
        {{ state.current.value.ruleBundleId }}
      </p>
      <p class="text-sm text-muted-foreground">
        验证 {{ state.current.value.verificationId }} · 本实例版本
        {{ state.current.value.adapterVersion }} · 原有效截止
        {{ state.current.value.validUntilUtc }} UTC
      </p>
      <label v-if="canApprove" class="grid min-w-0 max-w-xl gap-1 text-sm">
        撤销原因
        <Input.TextArea v-model:value="state.revokeReason.value" :rows="2" :maxlength="500" />
      </label>
      <Button
        v-if="canApprove"
        danger
        :disabled="!state.revokeReason.value.trim() || state.revoking.value"
        :loading="state.revoking.value"
        @click="confirmRevoke"
      >
        撤销灰度
      </Button>
    </div>
    <Alert v-if="scene?.deliveryAction === 'handoff' || scene?.platformKey === 'telegram'" type="info" show-icon
      message="该场景不支持按应用身份灰度。请用受控联调资格验证指定账号，普通发布需要独立上线批准。" />
    <template v-else-if="rule?.status === 'validated' && !scene?.canaryRuleBundleId">
      <div class="flex flex-wrap items-end gap-3 border-t border-border pt-4">
        <label class="grid min-w-0 gap-1 text-sm">
          原受控 Workspace ID
          <Input v-model:value="state.workspaceId.value" inputmode="numeric" />
        </label>
        <label class="grid min-w-0 gap-1 text-sm">
          独立签署的验证记录 ID
          <Input v-model:value="state.verificationId.value" inputmode="numeric" />
        </label>
        <Button
          :disabled="!canRead || !state.workspaceId.value.trim() || !state.verificationId.value.trim()"
          :loading="state.loading.value"
          @click="state.loadVerification()"
        >
          读取验证范围
        </Button>
      </div>
      <template v-if="state.verification.value">
        <p class="break-all text-sm">
          原验证账号 {{ state.verification.value.platformAccountId }} · 应用摘要
          {{ state.verification.value.applicationHash }} · 执行器
          {{ state.verification.value.adapterKey }} v{{ state.verification.value.adapterVersion }}
        </p>
        <p class="text-sm text-muted-foreground">
          原签署人 {{ state.verification.value.verifierUserId }} · 截止
          {{ state.verification.value.validUntilUtc }} UTC · 范围：
          {{ state.verification.value.scopeNote }}
        </p>
        <label v-if="canApprove" class="grid min-w-0 max-w-xl gap-1 text-sm">
          独立批准理由与局限
          <Input.TextArea v-model:value="state.reason.value" :rows="3" :maxlength="500" />
        </label>
        <Checkbox v-if="canApprove" v-model:checked="state.acknowledged.value">
          已独立核对原验证账号、应用授权与部署覆盖；不扩大至其他账号。
        </Checkbox>
        <div v-if="canApprove">
          <Button :disabled="!state.canSubmit.value" :loading="state.submitting.value" @click="confirmApproval">
            批准该账号灰度
          </Button>
        </div>
      </template>
    </template>
    <Alert
      v-else-if="rule && rule.status !== 'validated' && !state.current.value"
      type="warning"
      show-icon
      message="只有带原独立验证的 validated 规则可以申请单账号灰度。"
    />
    <div v-if="state.requestId.value" class="flex flex-wrap items-center gap-2 border-t border-border pt-4">
      <Button :loading="state.recovering.value" @click="state.recover()">按原请求回查</Button>
      <Button v-if="state.result.value" @click="state.clearResolved()">结束本次核对</Button>
      <p v-if="!state.result.value" class="break-all text-sm text-muted-foreground">
        原请求 {{ state.requestId.value }} · Workspace {{ state.requestWorkspace.value }}；
        结果不明时不要换键重提。
      </p>
    </div>
    <Alert
      v-if="state.result.value"
      type="info"
      show-icon
      :message="`灰度 ${state.result.value.id} 当前状态 ${state.result.value.status}；请刷新场景和受众核对。`"
    />
  </section>
</template>
