<script setup lang="ts">
import type { PlatformRule, SocialPlatformScene } from '../api/social-platform.api';
import { toRef } from 'vue';
import { Alert, Button, Input } from 'ant-design-vue';
import { useControlledReceiptRuntime } from '../model/useControlledReceiptRuntime';

const props = defineProps<{
  canRead: boolean;
  canEvidence: boolean;
  rule: null | PlatformRule;
  scene: null | SocialPlatformScene;
}>();
const { action, workspace, grant, attempt, reason, saved, busy, requestId, error, canRegister, record, clear } =
  useControlledReceiptRuntime(toRef(props, 'scene'), toRef(props, 'rule'), toRef(props, 'canRead'), toRef(props, 'canEvidence'));
</script>

<template>
  <section v-if="canRead && action && rule && (canEvidence || requestId)" class="grid gap-3 pb-5">
    <h3 class="text-base font-semibold">登记联调回执</h3>
    <p class="text-sm text-muted-foreground">
      请选择与联调资格一致的规则版本。尝试编号可在工作台的发布结果详情中找到。
      {{ action === 'handoff' ? '只核对用户完成交接的报告。' : action === 'submit' ? '只核对平台受理记录。' : '只核对已保存的草稿。' }}
      登记不会重新发送内容。
    </p>
    <div class="grid gap-3 sm:grid-cols-3">
      <label>测试空间编号<Input v-model:value="workspace" inputmode="numeric" :disabled="!!requestId || busy" /></label>
      <label>联调资格编号<Input v-model:value="grant" inputmode="numeric" :disabled="!!requestId || busy" /></label>
      <label>尝试编号<Input v-model:value="attempt" inputmode="numeric" :disabled="!!requestId || busy" /></label>
    </div>
    <label v-if="!requestId">登记原因<Input.TextArea v-model:value="reason" :maxlength="500" :rows="2" /></label>
    <Alert v-if="error" type="error" show-icon :message="error" />
    <Alert v-if="saved" type="success" show-icon :message="`已登记回执 ${saved.id}，可在联调材料中引用。`" />
    <div class="flex flex-wrap items-center gap-2">
      <Button v-if="!requestId" type="primary" :disabled="!canRegister" :loading="busy" @click="record(false)">
        核验并登记
      </Button>
      <Button v-else-if="saved" @click="clear()">结束本次核对</Button>
      <Button v-else :loading="busy" @click="record(true)">按原请求回查</Button>
      <span v-if="requestId" class="break-all text-sm text-muted-foreground">原请求 {{ requestId }}</span>
    </div>
  </section>
</template>
