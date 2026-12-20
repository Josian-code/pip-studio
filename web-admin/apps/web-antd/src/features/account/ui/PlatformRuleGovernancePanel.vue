<script setup lang="ts">
import type { PlatformRule, SocialPlatformScene } from '../api/social-platform.api';

import { toRef } from 'vue';

import { Alert, Button, Checkbox, Input, Modal } from 'ant-design-vue';

import { usePlatformRuleGovernanceRuntime } from '../model/usePlatformRuleGovernanceRuntime';
import PlatformProductionApprovalPanel from './PlatformProductionApprovalPanel.vue';

const props = defineProps<{
  canApprove: boolean;
  canRead: boolean;
  canReview: boolean;
  onChanged: () => void;
  rule: null | PlatformRule;
  scene: null | SocialPlatformScene;
}>();
const state = usePlatformRuleGovernanceRuntime(
  toRef(props, 'scene'), toRef(props, 'rule'),
  toRef(props, 'canRead'), toRef(props, 'canApprove'), props.onChanged,
);

function confirmSwitch() {
  Modal.confirm({
    title: state.action.value === 'rollback' ? '回滚平台规则' : '激活平台规则',
    content: '将切换当前场景的规则指针并退役原生效规则。服务端会复核独立签署、版本、适配器和审核状态；已有发布包与回执不会改写。',
    okText: '确认切换',
    cancelText: '取消',
    onOk: async () => { await state.submit(); },
  });
}

function confirmControlPlatform(deliveryOnly = false) {
  const platform = state.platform.value;
  const scene = props.scene;
  if (!platform || !scene) return;
  const enabling = deliveryOnly || platform.status !== 'active';
  Modal.confirm({
    title: deliveryOnly ? '开放平台发布' : enabling ? '开放平台目录' : '关闭平台目录',
    content: enabling
      ? '将开启平台的准备和提交开关。正式平台需要当前规则的独立上线批准。只有已开放的场景可供普通用户选择，发送前仍需确认。'
      : '关闭目录会阻止后续准备与提交；不会删除已有账号、发布包或回执。',
    okText: '确认',
    cancelText: '取消',
    onOk: async () => { await state.controlPlatform(enabling, platform.version, platform.platformKey, scene.sceneKey); },
  });
}

function confirmOpenScene() {
  Modal.confirm({
    title: '开放当前场景',
    content: '当前场景将允许通过账号、规则、适配器和最终确认门禁的普通准备与提交。正式平台将再次复核原上线批准及激活事件。',
    okText: '确认开放',
    cancelText: '取消',
    onOk: async () => { await state.openScene(); },
  });
}
</script>

<template>
  <section class="min-w-0 space-y-4">
    <Alert
      type="info"
      show-icon
      message="正式平台必须独立审阅账号覆盖及执行集群部署证据并签署上线批准。单账号验证不等于全量覆盖；批准到期不自动撤销已完成上线。"
    />
    <Alert v-if="state.error.value" type="error" show-icon :message="state.error.value" />
    <template v-if="scene">
      <div class="space-y-3 border-b border-border pb-4">
        <p class="text-sm">
          平台目录 {{ state.platform.value?.status || '读取中' }} ·
          <template v-if="state.deliveryClosed.value">普通发布未开放 · </template>
          场景 {{ scene?.disabled ? '未开放' : '已开放' }} ·
          当前规则 {{ scene?.currentRuleBundleId || '无' }}
        </p>
        <Alert v-if="state.controlError.value" type="error" show-icon :message="state.controlError.value" />
        <label v-if="canApprove" class="grid min-w-0 max-w-xl gap-1 text-sm">
          目录或场景开放原因
          <Input.TextArea v-model:value="state.controlReason.value" :rows="2" :maxlength="500" />
        </label>
        <div class="flex flex-wrap gap-2">
          <Button :disabled="!canRead || state.controlLoading.value" @click="state.loadPlatform()">
            刷新目录及场景
          </Button>
          <Button
            v-if="canApprove"
            :disabled="!state.canControlPlatform.value"
            :loading="state.controlLoading.value"
            @click="confirmControlPlatform()"
          >
            {{ state.platform.value?.status === 'active' ? '关闭平台目录' : '开放平台目录' }}
          </Button>
          <Button
            v-if="canApprove && state.deliveryClosed.value"
            :disabled="!state.canOpenDelivery.value"
            :loading="state.controlLoading.value"
            @click="confirmControlPlatform(true)"
          >
            开放平台发布
          </Button>
          <Button
            v-if="canApprove && scene?.disabled"
            :disabled="!state.canOpenScene.value"
            :loading="state.controlLoading.value"
            @click="confirmOpenScene"
          >
            开放当前场景
          </Button>
        </div>
        <p v-if="state.controlUncertain.value" class="text-sm text-muted-foreground">
          结果可能已写入。先刷新目录和场景核对，不要重复提交旧版本。
        </p>
      </div>
    </template>
    <div v-if="!state.testPlatform.value && rule" class="space-y-3">
      <div class="flex flex-wrap items-end gap-3">
        <label class="grid min-w-0 gap-1 text-sm">
          受控 Workspace ID
          <Input v-model:value="state.workspaceId.value" inputmode="numeric" />
        </label>
        <label class="grid min-w-0 gap-1 text-sm">
          正式上线批准 ID
          <Input v-model:value="state.productionApprovalId.value" inputmode="numeric" />
        </label>
        <Button :disabled="!canRead || state.loading.value" @click="state.loadProductionApproval()">
          读取上线批准
        </Button>
      </div>
      <Alert
        v-if="state.productionApproval.value"
        type="info"
        show-icon
        :message="`批准 ${state.productionApproval.value.id} · 截止 ${state.productionApproval.value.validUntilUtc} UTC`"
        :description="state.productionApproval.value.accountCoverageNote"
      />
      <PlatformProductionApprovalPanel
        :scene="scene"
        :rule="rule"
        :verification="state.verification.value"
        :can-read="canRead && canReview"
        :can-approve="canApprove && canReview"
        :on-adopted="state.adoptProductionApproval"
      />
    </div>
    <template v-if="rule && ['validated', 'canary', 'retired'].includes(rule.status)">
      <p class="break-all text-sm">
        {{ state.action.value === 'rollback' ? '回滚目标' : '待生效规则' }}
        {{ rule.ruleBundleId }} · 当前生效 {{ scene?.currentRuleBundleId || '无' }} · 场景 CAS {{ scene?.version }}
      </p>
      <div class="flex flex-wrap items-end gap-3">
        <label class="grid min-w-0 gap-1 text-sm">
          原受控 Workspace ID
          <Input v-model:value="state.workspaceId.value" inputmode="numeric" />
        </label>
        <label class="grid min-w-0 gap-1 text-sm">
          独立验证记录 ID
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
          签署账号 {{ state.verification.value.platformAccountId }} · 应用摘要
          {{ state.verification.value.applicationHash }} · 执行器
          {{ state.verification.value.adapterKey }} v{{ state.verification.value.adapterVersion }}
        </p>
        <p class="text-sm text-muted-foreground">
          验证截止 {{ state.verification.value.validUntilUtc }} UTC · 范围：
          {{ state.verification.value.scopeNote }}
        </p>
        <label v-if="canApprove" class="grid min-w-0 max-w-xl gap-1 text-sm">
          切换原因
          <Input.TextArea v-model:value="state.reason.value" :rows="3" :maxlength="500" />
        </label>
        <Checkbox v-if="canApprove" v-model:checked="state.acknowledged.value">
          已独立核对签署范围、当前规则及本次开放范围
        </Checkbox>
        <Button
          v-if="canApprove"
          :disabled="!state.canSubmit.value"
          :loading="state.submitting.value"
          @click="confirmSwitch"
        >
          {{ state.action.value === 'rollback' ? '回滚至此版本' : '激活此版本' }}
        </Button>
      </template>
    </template>
    <div v-if="state.requestId.value" class="flex flex-wrap items-center gap-2 border-t border-border pt-4">
      <Button :loading="state.recovering.value" @click="state.recover()">按原请求回查</Button>
      <Button v-if="state.result.value" @click="state.clearResolved()">结束本次核对</Button>
      <p class="break-all text-sm text-muted-foreground">
        原请求 {{ state.requestId.value }} · 场景 {{ state.requestScene.value }}；
        响应不明时不要换键重复切换。
      </p>
    </div>
    <Alert
      v-if="state.result.value"
      type="success"
      show-icon
      :message="`请求 ${state.result.value.transition.requestId} 已记录；当前指针请刷新场景核对。`"
    />
  </section>
</template>
