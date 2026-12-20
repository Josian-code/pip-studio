<script setup lang="ts">
import type {
  PlatformRule,
  PlatformRuleTestGrant,
  SocialPlatformScene,
} from '../api/social-platform.api';
import { toRef } from 'vue';
import { Alert, Button, Input, Pagination, Table, Tag } from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';
import { usePlatformTestGrantRuntime } from '../model/usePlatformTestGrantRuntime';

const props = defineProps<{
  canRead: boolean;
  canReview: boolean;
  rule: null | PlatformRule;
  scene: null | SocialPlatformScene;
}>();
const state = usePlatformTestGrantRuntime(
  toRef(props, 'scene'),
  toRef(props, 'rule'),
  toRef(props, 'canRead'),
  toRef(props, 'canReview'),
);
const columns = [
  { title: '资格', dataIndex: 'id', key: 'id', width: 180 },
  { title: '账号', dataIndex: 'platformAccountId', key: 'platformAccountId', width: 120 },
  { title: '状态', key: 'status', width: 100 },
  { title: '截止时间（UTC）', dataIndex: 'validUntil', key: 'validUntil', width: 220 },
  { title: '操作', key: 'action', width: 185 },
];

function revokeGrant(record: unknown) {
  if (record && typeof record === 'object' && 'id' in record) {
    void state.revoke(record as PlatformRuleTestGrant);
  }
}
</script>

<template>
  <section class="grid min-w-0 gap-3 border-t border-border pt-4">
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div>
        <h3 class="text-base font-semibold">受控联调资格</h3>
        <p class="text-sm text-muted-foreground">
          只允许指定账号使用当前草稿规则执行受控动作；不改变规则状态，也不替代最终发布确认。
        </p>
      </div>
      <Button :loading="state.loading.value" @click="state.load()">
        <template #icon><RefreshCw :size="16" /></template>
        刷新
      </Button>
    </div>
    <Alert v-if="scene?.platformKey === 'telegram' && scene.deliveryAction === 'submit'"
      type="warning" show-icon message="联调确认后会真实发送到所选频道，请使用专用测试频道。" />
    <Alert v-if="scene?.deliveryAction === 'handoff'" type="info" show-icon
      message="联调将生成交接材料，需在客户端核对账号、完成操作并报告交接。" />
    <Alert
      v-if="rule?.status !== 'draft'"
      type="info"
      show-icon
      message="只有草稿规则可以签发受控联调资格。规则验证、灰度和正式上线使用各自的治理入口。"
    />
    <div v-else-if="canReview" class="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
      <label class="grid gap-1 text-sm">
        测试空间编号
        <Input v-model:value="state.workspaceId.value" inputmode="numeric" />
      </label>
      <label class="grid gap-1 text-sm">
        测试账号 ID
        <Input v-model:value="state.accountId.value" inputmode="numeric" />
      </label>
      <label class="grid gap-1 text-sm">
        截止时间（UTC）
        <Input v-model:value="state.validUntil.value" placeholder="2026-10-01T12:00:00" />
      </label>
      <label class="grid gap-1 text-sm sm:col-span-2 lg:col-span-4">
        资格原因
        <Input.TextArea v-model:value="state.reason.value" :rows="2" :maxlength="500" />
      </label>
      <Button
        type="primary"
        :loading="state.submitting.value"
        :disabled="!state.canIssue.value"
        @click="state.issue()"
      >
        签发资格
      </Button>
    </div>
    <Alert
      v-else-if="rule?.status === 'draft'"
      type="info"
      show-icon
      message="当前账号只有读取权限，不能签发或撤销受控联调资格。"
    />
    <div v-if="state.requestId.value" class="flex flex-wrap items-center gap-2">
      <Button :loading="state.recovering.value" @click="state.recover()">按原请求回查</Button>
      <Button v-if="state.result.value" @click="state.clearResolved()">结束本次核对</Button>
      <span class="break-all text-sm text-muted-foreground">
        原请求 {{ state.requestId.value }}；响应不明时保留原键，不重复签发。
      </span>
    </div>
    <Alert v-if="state.error.value" type="error" show-icon :message="state.error.value" />
    <Alert
      v-if="state.result.value"
      type="success"
      show-icon
      :message="`资格 ${state.result.value.id} 已记录，请核对有效期与状态。`"
    />
    <label v-if="state.grants.value.length" class="grid gap-1 text-sm">
      工作台定稿的正文编号
      <Input v-model:value="state.bodyId.value" inputmode="numeric" placeholder="从同一测试空间的作品定稿详情复制" />
      <span class="text-muted-foreground">打开工作台后仍需手动准备和确认。请以签发资格指定的成员身份操作。</span>
    </label>
    <Table
      :columns="columns"
      :data-source="state.grants.value"
      :loading="state.loading.value"
      :pagination="false"
      :scroll="{ x: 760 }"
      row-key="id"
    >
      <template #bodyCell="{ column, record }">
        <Tag v-if="column.key === 'status'" :color="record.status === 'issued' ? 'green' : 'default'">
          {{ record.status }}
        </Tag>
        <div v-else-if="column.key === 'action' && record.status === 'issued'" class="flex items-center">
          <Button type="link" :href="state.testEntry(record as PlatformRuleTestGrant) || undefined"
            :disabled="!state.testEntry(record as PlatformRuleTestGrant)" target="_blank" rel="noopener noreferrer">
            打开联调
          </Button>
          <Button v-if="canReview"
          danger
          type="link"
          :loading="state.revoking.value"
          :disabled="!state.reason.value.trim()"
          @click="revokeGrant(record)"
        >
            撤销
          </Button>
        </div>
      </template>
    </Table>
    <Pagination
      v-if="state.total.value > 20"
      :total="state.total.value"
      :page-size="20"
      :show-size-changer="false"
      @change="state.load"
    />
  </section>
</template>
