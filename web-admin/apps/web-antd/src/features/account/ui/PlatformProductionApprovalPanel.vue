<script setup lang="ts">
import type {
  PlatformProductionApproval,
  PlatformRule,
  PlatformRuleVerification,
  SocialPlatformScene,
} from '../api/social-platform.api';

import { toRef } from 'vue';

import { Alert, Button, Checkbox, Input, Modal } from 'ant-design-vue';

import { usePlatformProductionApprovalRuntime } from '../model/usePlatformProductionApprovalRuntime';

const props = defineProps<{
  canApprove: boolean;
  canRead: boolean;
  onAdopted: (value: PlatformProductionApproval) => void;
  rule: null | PlatformRule;
  scene: null | SocialPlatformScene;
  verification: null | PlatformRuleVerification;
}>();
const state = usePlatformProductionApprovalRuntime(
  toRef(props, 'scene'), toRef(props, 'rule'), toRef(props, 'verification'),
  toRef(props, 'canRead'), toRef(props, 'canApprove'), props.onAdopted,
);

function confirmApprove() {
  Modal.confirm({
    title: '批准正式平台扩大开放范围',
    content: '批准范围是所有符合该规则且各自已授权的账号，不局限于原联调账号。请核对授权类别、样本差异、全部执行实例的部署版本与可用容量。该批准不自动激活、开放或发送。',
    okText: '确认批准',
    cancelText: '取消',
    onOk: async () => { await state.submit(); },
  });
}
</script>

<template>
  <section class="min-w-0 space-y-3 border-t border-border pt-4">
    <h3 class="text-sm font-medium">正式上线范围批准</h3>
    <Alert v-if="state.error.value" type="error" show-icon :message="state.error.value" />
    <template v-if="verification && !state.requestId.value">
      <div class="grid max-w-3xl gap-3 sm:grid-cols-2">
        <label class="grid min-w-0 gap-1 text-sm">
          覆盖及部署原件 ID
          <Input v-model:value="state.artifactId.value" inputmode="numeric" />
        </label>
        <label class="grid min-w-0 gap-1 text-sm">
          原件提交人 ID
          <Input v-model:value="state.artifactUploaderId.value" inputmode="numeric" />
        </label>
        <label class="grid min-w-0 gap-1 text-sm sm:col-span-2">
          原件 SHA-256
          <Input v-model:value="state.artifactHash.value" />
        </label>
      </div>
      <Button :disabled="!state.canDownload.value" :loading="state.loading.value" @click="state.download()">
        读取私有原件
      </Button>
      <Checkbox v-model:checked="state.reviewed.value" :disabled="!state.downloaded.value">
        已检查原件中的账号覆盖和整个执行集群部署证据
      </Checkbox>
      <template v-if="canApprove">
        <label class="grid min-w-0 max-w-3xl gap-1 text-sm">
          账号覆盖范围与限制
          <Input.TextArea v-model:value="state.accountCoverageNote.value" :rows="3" :maxlength="1000" />
        </label>
        <label class="grid min-w-0 max-w-3xl gap-1 text-sm">
          执行集群版本、容量与回退证据
          <Input.TextArea v-model:value="state.workerDeploymentNote.value" :rows="3" :maxlength="1000" />
        </label>
        <label class="grid min-w-0 max-w-xl gap-1 text-sm">
          批准使用截止（本地时间）
          <Input v-model:value="state.validUntilLocal.value" type="datetime-local" />
        </label>
        <label class="grid min-w-0 max-w-3xl gap-1 text-sm">
          独立批准理由
          <Input.TextArea v-model:value="state.reason.value" :rows="2" :maxlength="500" />
        </label>
        <Checkbox v-model:checked="state.acknowledged.value">
          批准所有兼容且各自已授权账号开放；已核对原单账号验证不能代表全部账号和执行实例
        </Checkbox>
        <Button :disabled="!state.canSubmit.value" :loading="state.loading.value" @click="confirmApprove">
          签署正式上线批准
        </Button>
      </template>
    </template>
    <div v-if="state.requestId.value" class="flex flex-wrap items-center gap-2">
      <p class="break-all text-sm">原批准请求 {{ state.requestId.value }}</p>
      <Button :disabled="!canRead" :loading="state.loading.value" @click="state.recover()">
        按原请求回查
      </Button>
      <Button v-if="state.result.value" @click="state.clearResolved()">结束批准核对</Button>
    </div>
    <Alert
      v-if="state.result.value"
      type="success"
      show-icon
      :message="`批准 ${state.result.value.id} 已记录；使用截止 ${state.result.value.validUntilUtc} UTC`"
    />
  </section>
</template>
