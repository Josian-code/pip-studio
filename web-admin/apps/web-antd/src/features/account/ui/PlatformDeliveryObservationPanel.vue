<script setup lang="ts">
import type {
  PlatformRule,
  SocialPlatformScene,
} from '../api/social-platform.api';

import { toRef } from 'vue';
import { Alert, Button, Input, Pagination, Table, Tag } from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';

import { usePlatformControlledAttemptRecordRuntime } from '../model/usePlatformControlledAttemptRecordRuntime';
import { usePlatformDeliveryObservationRuntime } from '../model/usePlatformDeliveryObservationRuntime';

const props = defineProps<{
  scene: null | SocialPlatformScene;
  rule: null | PlatformRule;
  canRead: boolean;
  canEvidence: boolean;
  initialWorkspaceId?: string;
  initialAttemptId?: string;
}>();
const state = usePlatformDeliveryObservationRuntime(
  toRef(props, 'scene'),
  toRef(props, 'rule'),
  toRef(props, 'canRead'),
  toRef(props, 'canEvidence'),
);
const outcomeRecords = usePlatformControlledAttemptRecordRuntime(
  toRef(props, 'scene'),
  toRef(props, 'rule'),
  toRef(props, 'canRead'),
  toRef(props, 'canEvidence'),
  state.workspaceId,
  state.attemptId,
  state.outcome,
);
if (props.initialWorkspaceId) state.workspaceId.value = props.initialWorkspaceId;
if (props.initialAttemptId) state.attemptId.value = props.initialAttemptId;
const columns = [
  { title: '登记时间', dataIndex: 'createTime', key: 'createTime', width: 190 },
  { title: '空间', key: 'workspaceId', width: 160 },
  { title: '尝试', key: 'attemptId', width: 180 },
  { title: '草稿回执', key: 'receiptId', width: 180 },
  { title: '执行器版本', key: 'adapterVersion', width: 130 },
  { title: '规则摘要', dataIndex: 'ruleHash', key: 'ruleHash', width: 320 },
];
const outcomeColumns = [
  { title: '登记时间', dataIndex: 'createTime', key: 'createTime', width: 190 },
  { title: '内部状态', key: 'attemptStatus', width: 120 },
  { title: 'Attempt', key: 'attemptId', width: 170 },
  { title: '内部观察回执', key: 'receiptId', width: 170 },
  { title: '资格复核', key: 'effectCheckedAt', width: 210 },
  { title: '执行器版本', key: 'adapterVersion', width: 130 },
];
</script>

<template>
  <section class="min-w-0 space-y-4">
    <Alert
      type="info"
      show-icon
      message="只核对并登记已有草稿或受控异常的内部观察，不发稿，不证明平台最终结果或规则生效。"
    />
    <p v-if="!rule" class="text-sm text-muted-foreground">
      在规则版本中选择一个具体版本后，再核对发布事实。
    </p>
    <div class="grid gap-3 sm:grid-cols-2">
      <label class="grid gap-1 text-sm">
        Workspace ID
        <Input
          v-model:value="state.workspaceId.value"
          inputmode="numeric"
          placeholder="具有发布读取权限的空间 ID"
        />
      </label>
      <label class="grid gap-1 text-sm">
        Attempt ID
        <Input
          v-model:value="state.attemptId.value"
          inputmode="numeric"
          placeholder="已有草稿提交尝试 ID"
        />
      </label>
    </div>
    <div class="flex flex-wrap gap-2">
      <Button
        :disabled="!state.canInspect.value"
        :loading="state.inspecting.value"
        @click="state.inspect()"
      >
        核对回执链
      </Button>
      <Button
        :disabled="!state.canInspectOutcome.value"
        :loading="state.inspectingOutcome.value"
        @click="state.inspectOutcome()"
      >
        核对失败/未知
      </Button>
      <Button
        v-if="canEvidence"
        type="primary"
        :disabled="!state.canRecord.value"
        :loading="state.recording.value"
        @click="state.record()"
      >
        登记观察
      </Button>
      <Button
        v-if="state.requestId.value"
        :loading="state.recovering.value"
        @click="state.recover()"
      >
        按原请求恢复
      </Button>
      <Button
        v-if="state.observation.value && state.requestId.value"
        @click="state.clearResolvedRequest()"
      >
        开始下一条
      </Button>
    </div>
    <Alert
      v-if="state.uncertain.value"
      type="warning"
      show-icon
      :message="`登记结果待核对。原请求 ${state.requestId.value}，空间 ${state.requestWorkspaceId.value}；不要创建新请求。`"
    />
    <Alert
      v-if="state.error.value"
      type="error"
      show-icon
      :message="state.error.value"
    />
    <dl
      v-if="state.inspected.value"
      class="grid min-w-0 gap-x-4 gap-y-2 border-y border-border py-3 text-sm sm:grid-cols-2"
    >
      <div>
        <dt class="text-muted-foreground">确认操作者 / 账号</dt>
        <dd class="break-all">
          {{ state.inspected.value.operatorUserId }} /
          {{ state.inspected.value.platformAccountId }}
        </dd>
      </div>
      <div>
        <dt class="text-muted-foreground">场景 / 动作</dt>
        <dd class="break-all">
          {{ state.inspected.value.sceneKey }} /
          {{ state.inspected.value.deliveryAction }}
        </dd>
      </div>
      <div>
        <dt class="text-muted-foreground">冻结包 / 草稿回执</dt>
        <dd class="break-all">
          {{ state.inspected.value.packageVersionId }} /
          {{ state.inspected.value.receiptId }}
        </dd>
      </div>
      <div>
        <dt class="text-muted-foreground">回执时间</dt>
        <dd>{{ state.inspected.value.receivedTime }}</dd>
      </div>
      <div>
        <dt class="text-muted-foreground">执行器版本</dt>
        <dd>
          {{
            typeof state.inspected.value.adapterVersion === 'number'
              ? state.inspected.value.adapterVersion
              : '历史未知'
          }}
        </dd>
      </div>
    </dl>
    <section
      v-if="state.outcome.value"
      class="min-w-0 space-y-3 border-y border-border py-3"
    >
      <Alert
        type="warning"
        show-icon
        message="仅有内部异常记录；失败不等于平台拒绝，未知结果需要另外核对。资格复核时间也不能证明已经调用平台。"
      />
      <dl class="grid min-w-0 gap-x-4 gap-y-2 text-sm sm:grid-cols-2">
        <div>
          <dt class="text-muted-foreground">内部状态 / 最后步骤</dt>
          <dd class="break-all">
            {{ state.outcome.value.attemptStatus }} /
            {{ state.outcome.value.step }}
          </dd>
        </div>
        <div>
          <dt class="text-muted-foreground">操作者 / 目标账号</dt>
          <dd class="break-all">
            {{ state.outcome.value.operatorUserId }} /
            {{ state.outcome.value.platformAccountId }}
          </dd>
        </div>
        <div>
          <dt class="text-muted-foreground">冻结包 / 原资格</dt>
          <dd class="break-all">
            {{ state.outcome.value.packageVersionId }} /
            {{ state.outcome.value.testGrantId }}
          </dd>
        </div>
        <div>
          <dt class="text-muted-foreground">内部观察回执</dt>
          <dd class="break-all">{{ state.outcome.value.observationReceiptId }}</dd>
        </div>
        <div>
          <dt class="text-muted-foreground">确认意图 / 交付任务</dt>
          <dd class="break-all">
            {{ state.outcome.value.commandId }} /
            {{ state.outcome.value.jobId }}
          </dd>
        </div>
        <div>
          <dt class="text-muted-foreground">原执行器版本</dt>
          <dd>
            {{
              typeof state.outcome.value.adapterVersion === 'number'
                ? state.outcome.value.adapterVersion
                : '未绑定'
            }}
          </dd>
        </div>
        <div>
          <dt class="text-muted-foreground">副作用前资格复核</dt>
          <dd>{{ state.outcome.value.testGrantEffectCheckedAtUtc || '无记录' }}</dd>
        </div>
        <div>
          <dt class="text-muted-foreground">尝试开始 / 结束</dt>
          <dd class="break-all">
            {{ state.outcome.value.startedTime }} /
            {{ state.outcome.value.finishedTime }}
          </dd>
        </div>
      </dl>
    </section>
    <div class="flex flex-wrap gap-2">
      <Button
        v-if="canEvidence"
        :disabled="!outcomeRecords.canRecord.value"
        :loading="outcomeRecords.recording.value"
        @click="outcomeRecords.record()"
      >
        登记异常观察
      </Button>
      <Button
        v-if="outcomeRecords.requestId.value"
        :loading="outcomeRecords.recovering.value"
        @click="outcomeRecords.recover()"
      >
        恢复异常原请求
      </Button>
      <Button
        v-if="outcomeRecords.recorded.value && outcomeRecords.requestId.value"
        @click="outcomeRecords.clearResolvedRequest()"
      >
        下一条异常
      </Button>
    </div>
    <Alert
      v-if="outcomeRecords.uncertain.value"
      type="warning"
      show-icon
      :message="`异常登记待核对。原请求 ${outcomeRecords.requestId.value}，空间 ${outcomeRecords.requestWorkspaceId.value}；不要换键重复登记。`"
    />
    <Alert
      v-if="outcomeRecords.error.value"
      type="error"
      show-icon
      :message="outcomeRecords.error.value"
    />
    <Alert
      v-if="outcomeRecords.recorded.value"
      type="info"
      show-icon
      :message="`内部观察 ${outcomeRecords.recorded.value.id} 已登记；仍需独立核对平台最终结果，不作为规则验证通过。`"
    />
    <Alert
      v-if="state.observation.value"
      type="success"
      show-icon
      :message="`观察记录 ${state.observation.value.id} 已保存；不作为真实测试或上线资格。`"
    />
    <div
      class="flex flex-wrap items-center justify-between gap-2 border-t border-border pt-4"
    >
      <h3 class="text-sm font-semibold">本空间所选规则的投递观察</h3>
      <Button
        :disabled="!rule || !state.workspaceId.value"
        :loading="state.listing.value"
        @click="state.loadPage(1)"
      >
        <template #icon><RefreshCw :size="16" /></template>
        读取历史
      </Button>
    </div>
    <Alert
      v-if="state.historyError.value"
      type="error"
      show-icon
      :message="state.historyError.value"
    />
    <Table
      :columns="columns"
      :data-source="state.records.value"
      :loading="state.listing.value"
      :pagination="false"
      :scroll="{ x: 1030 }"
      row-key="id"
    >
      <template #bodyCell="{ column, record }">
        <span v-if="column.key === 'workspaceId'">
          {{ record.evidence.workspaceId }}
        </span>
        <span v-else-if="column.key === 'attemptId'">
          {{ record.evidence.attemptId }}
        </span>
        <Tag v-else-if="column.key === 'receiptId'" color="default">
          {{ record.evidence.receiptId }} · 草稿观察
        </Tag>
        <span v-else-if="column.key === 'adapterVersion'">
          {{
            typeof record.evidence.adapterVersion === 'number'
              ? record.evidence.adapterVersion
              : '历史未知'
          }}
        </span>
        <code v-else-if="column.key === 'ruleHash'" class="break-all text-xs">
          {{ record.ruleHash }}
        </code>
      </template>
    </Table>
    <Pagination
      v-if="state.total.value"
      class="text-right"
      :current="state.page.value"
      :page-size="20"
      :total="state.total.value"
      :show-size-changer="false"
      @change="state.loadPage($event)"
    />
    <div
      class="flex flex-wrap items-center justify-between gap-2 border-t border-border pt-4"
    >
      <h3 class="text-sm font-semibold">本空间所选规则的受控异常观察</h3>
      <Button
        :disabled="!rule || !state.workspaceId.value"
        :loading="outcomeRecords.listing.value"
        @click="outcomeRecords.loadPage(1)"
      >
        <template #icon><RefreshCw :size="16" /></template>
        读取异常历史
      </Button>
    </div>
    <Alert
      v-if="outcomeRecords.historyError.value"
      type="error"
      show-icon
      :message="outcomeRecords.historyError.value"
    />
    <Table
      :columns="outcomeColumns"
      :data-source="outcomeRecords.records.value"
      :loading="outcomeRecords.listing.value"
      :pagination="false"
      :scroll="{ x: 990 }"
      row-key="id"
    >
      <template #bodyCell="{ column, record }">
        <Tag v-if="column.key === 'attemptStatus'" :color="record.outcome.attemptStatus === 'unknown' ? 'orange' : 'default'">
          {{ record.outcome.attemptStatus }}
        </Tag>
        <span v-else-if="column.key === 'attemptId'">
          {{ record.outcome.attemptId }}
        </span>
        <span v-else-if="column.key === 'receiptId'">
          {{ record.outcome.observationReceiptId }}
        </span>
        <span v-else-if="column.key === 'effectCheckedAt'">
          {{ record.outcome.testGrantEffectCheckedAtUtc || '无记录' }}
        </span>
        <span v-else-if="column.key === 'adapterVersion'">
          {{
            typeof record.outcome.adapterVersion === 'number'
              ? record.outcome.adapterVersion
              : '未绑定'
          }}
        </span>
      </template>
    </Table>
    <Pagination
      v-if="outcomeRecords.total.value"
      class="text-right"
      :current="outcomeRecords.page.value"
      :page-size="20"
      :total="outcomeRecords.total.value"
      :show-size-changer="false"
      @change="outcomeRecords.loadPage($event)"
    />
  </section>
</template>
