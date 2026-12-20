<script setup lang="ts">
import type { PlatformRule, SocialPlatformScene } from '../api/social-platform.api';

import { toRef } from 'vue';
import { Alert, Button, Checkbox, Input, Modal } from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';

import {
  usePlatformRuleVerificationRuntime,
  VERIFICATION_SCOPES,
} from '../model/usePlatformRuleVerificationRuntime';

const props = defineProps<{
  scene: null | SocialPlatformScene;
  rule: null | PlatformRule;
  canRead: boolean;
  canVerify: boolean;
}>();
const state = usePlatformRuleVerificationRuntime(
  toRef(props, 'scene'), toRef(props, 'rule'),
  toRef(props, 'canRead'), toRef(props, 'canVerify'),
);

function confirmVerification() {
  Modal.confirm({
    title: '签署规则验证',
    content: '确认已独立查阅官方资料和五类所选材料原件，并核对真实账号、适用的应用授权或客户端交接权限、字段媒体、异常及 Worker 覆盖。签署后规则进入 validated，但不会开放灰度或普通发送。',
    okText: '确认签署',
    cancelText: '返回核对',
    onOk: async () => { await state.submit(); },
  });
}
</script>

<template>
  <section class="min-w-0 space-y-4">
    <Alert
      type="info"
      show-icon
      message="本页只为审核中规则签署有期限的验证决议。validated 仍不是灰度、生效或可投递。"
    />
    <Alert v-if="scene?.deliveryAction === 'handoff'" type="info" show-icon
      message="此场景仅核对材料和用户交接报告。请独立检查客户端实际账号和操作结果。" />
    <Alert v-if="scene?.platformKey === 'telegram' && scene.deliveryAction === 'submit'" type="warning" show-icon
      message="发送到频道会产生真实消息，请核对机器人权限、频道和返回的消息编号。" />
    <Alert v-if="state.needsProviderStatus.value" type="warning" show-icon
      message="投稿须引用同一受控受理 Attempt 的最新已认证 public 审核回执；测试协议的 public 仅是模拟结果，不证明真实平台公开。" />
    <p v-if="!rule" class="text-sm text-muted-foreground">请先在规则版本页选择明确版本。</p>
    <Alert
      v-else-if="rule.status !== 'inReview'"
      type="warning"
      show-icon
      message="所选规则不在审核中；仅可按原请求回查历史签署。"
    />
    <div class="flex flex-wrap items-end gap-3">
      <label class="grid min-w-0 flex-1 gap-1 text-sm sm:max-w-72">
        受控 Workspace ID
        <Input v-model:value="state.workspaceId.value" inputmode="numeric" />
      </label>
      <Button
        :disabled="!canRead || rule?.status !== 'inReview' || !state.workspaceId.value.trim()"
        :loading="state.loading.value"
        @click="state.loadDossier()"
      >
        <template #icon><RefreshCw :size="16" /></template>
        读取原版本
      </Button>
    </div>
    <Alert v-if="state.error.value" type="error" show-icon :message="state.error.value" />
    <template v-if="state.dossier.value">
      <p class="break-all text-sm">
        {{ state.dossier.value.transition.sceneKey }} · 原 CAS
        {{ state.dossier.value.transition.ruleVersionBefore }} · 当前 CAS
        {{ state.dossier.value.currentRuleVersion }} · 转移
        {{ state.dossier.value.transition.id }}
      </p>
      <Alert
        v-if="!state.dossier.value.sourceReviewLinked || !state.dossier.value.currentSnapshotMatches"
        type="error"
        show-icon
        message="原评审或当前规则版本不一致，必须停止签署并核对历史。"
      />
      <p class="text-sm text-muted-foreground">
        材料意见索引不等于真实权限或部署覆盖。请在「联调材料」核对原件和意见 ID，
        在「独立评审」核对官方资料与原评审，再逐项选择。
      </p>
      <div v-if="canVerify" class="grid gap-3 border-t border-border pt-4 sm:grid-cols-2">
        <label class="grid min-w-0 gap-1 text-sm">
          原评审引用的官方资料 ID
          <Input v-model:value="state.officialEvidenceId.value" inputmode="numeric" />
        </label>
        <label v-if="state.needsProviderStatus.value" class="grid min-w-0 gap-1 text-sm">
          原投稿最新已认证公开审核回执 ID
          <Input v-model:value="state.providerStatusReceiptId.value" inputmode="numeric" />
        </label>
        <label class="grid min-w-0 gap-1 text-sm">
          验证有效截止时间（UTC，YYYY-MM-DDTHH:mm:ss）
          <Input v-model:value="state.validUntilUtc.value" placeholder="2026-09-26T12:00:00" />
        </label>
        <label v-for="scope in VERIFICATION_SCOPES" :key="scope.key" class="grid min-w-0 gap-1 text-sm">
          {{ scope.key === 'applicationAuthorization' && scene?.deliveryAction === 'handoff' ? '客户端交接权限' : scope.label }}的独立意见 ID
          <Input v-model:value="state.assessmentIds.value[scope.key]" inputmode="numeric" />
        </label>
        <label class="grid min-w-0 gap-1 text-sm sm:col-span-2">
          实际核对范围
          <Input.TextArea v-model:value="state.scopeNote.value" :rows="2" :maxlength="500" />
        </label>
        <label class="grid min-w-0 gap-1 text-sm sm:col-span-2">
          签署理由与局限
          <Input.TextArea v-model:value="state.reason.value" :rows="2" :maxlength="500" />
        </label>
        <Checkbox v-model:checked="state.acknowledged.value" class="sm:col-span-2">
          已逐一查阅原件，核对场景适用范围和对应的交付凭证。
        </Checkbox>
        <div class="flex flex-wrap gap-2 sm:col-span-2">
          <Button
            :disabled="!state.canSubmit.value"
            :loading="state.submitting.value"
            @click="confirmVerification"
          >
            签署验证
          </Button>
        </div>
      </div>
    </template>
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
      :message="`验证记录 ${state.result.value.id}，截止 ${state.result.value.validUntilUtc} UTC。刷新规则列表核对状态；未开放灰度或普通发送。`"
    />
    <p v-if="state.result.value" class="break-words text-sm text-muted-foreground">
      核对范围：{{ state.result.value.scopeNote }} · 签署理由：{{ state.result.value.reason }}
    </p>
  </section>
</template>
