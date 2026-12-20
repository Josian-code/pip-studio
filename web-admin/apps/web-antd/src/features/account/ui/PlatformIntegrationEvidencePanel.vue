<script setup lang="ts">
import type { PlatformRule, SocialPlatformScene } from '../api/social-platform.api';

import { toRef } from 'vue';
import { Alert, Button, Checkbox, Input, Pagination, Select, Table, Tag } from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';

import { usePlatformIntegrationEvidenceRuntime } from '../model/usePlatformIntegrationEvidenceRuntime';

const props = defineProps<{
  scene: null | SocialPlatformScene;
  rule: null | PlatformRule;
  canRead: boolean;
  canEvidence: boolean;
  canReview: boolean;
}>();
const state = usePlatformIntegrationEvidenceRuntime(
  toRef(props, 'scene'),
  toRef(props, 'rule'),
  toRef(props, 'canRead'),
  toRef(props, 'canEvidence'),
  toRef(props, 'canReview'),
);
const sourceOptions = [
  { value: 'accountInspection', label: '账号页面检查' },
  { value: 'providerConsole', label: '平台控制台' },
  { value: 'providerSupport', label: '平台支持反馈' },
];
const outcomeOptions = [
  { value: 'draftVisible', label: '人工观察草稿可见' },
  { value: 'handoffReported', label: '用户已报告交接' },
  { value: 'submissionVisible', label: '人工观察投稿受理可见' },
  { value: 'rejected', label: '人工观察拒绝' },
  { value: 'unresolved', label: '尚不能判断' },
];
const deviceOptions = [
  { value: 'serverWorker', label: '服务端 Worker' },
  { value: 'webClient', label: '网页端' },
  { value: 'mobileClient', label: '移动端' },
];
const scopeOptions = [
  { value: 'accountIdentity', label: '账号身份' },
  { value: 'applicationAuthorization', label: '应用授权或客户端交接权限' },
  { value: 'fieldsAndMedia', label: '字段与媒体' },
  { value: 'failureOrUnknown', label: '失败或结果未知' },
  { value: 'workerDeployment', label: 'Worker 部署范围' },
];
const decisionOptions = [
  { value: 'corroborated', label: '材料支持此范围声明' },
  { value: 'contradicted', label: '材料与声明矛盾' },
  { value: 'inconclusive', label: '材料不足，无法判断' },
];
const submissionColumns = [
  { title: '提交时间', dataIndex: 'createTime', key: 'createTime', width: 190 },
  { title: '材料 ID', dataIndex: 'id', key: 'id', width: 150 },
  { title: '观察 / Attempt', key: 'observation', width: 250 },
  { title: '人工声明', key: 'outcome', width: 190 },
  { title: '来源 / 原件摘要', key: 'artifact', width: 290 },
  { title: '核对', key: 'action', width: 90 },
];
const assessmentColumns = [
  { title: '登记时间', dataIndex: 'createTime', key: 'createTime', width: 190 },
  { title: '材料 ID', dataIndex: 'submissionId', key: 'submissionId', width: 150 },
  { title: '范围 / 意见', key: 'decision', width: 260 },
  { title: '核对理由及局限', dataIndex: 'reason', key: 'reason', width: 340 },
  { title: '评审人', dataIndex: 'reviewerUserId', key: 'reviewerUserId', width: 150 },
];

function chooseFile(event: Event) {
  const input = event.target as HTMLInputElement;
  state.file.value = input.files?.[0];
}
</script>

<template>
  <section class="min-w-0 space-y-5">
    <Alert type="info" show-icon message="联调材料和独立意见只供人工核对，不等于平台验收、规则批准或开放发送。原件仅授权人员可读回。" />
    <Alert v-if="scene?.deliveryAction === 'handoff'" type="info" show-icon
      message="请填写实际接收客户端应用标识的摘要，核验用户选择账号及交接权限。此场景不要求平台 API 授权，用户报告只证明交接。" />
    <Alert v-else-if="scene?.platformKey === 'telegram'" type="info" show-icon
      message="请填写实际机器人数字 ID 的摘要，核对受控频道和发消息权限。不要上传或填写 Bot Token。" />
    <p v-if="!rule" class="text-sm text-muted-foreground">
      请先在规则版本页签选择要核对的版本。
    </p>
    <div class="flex flex-wrap items-end gap-3">
      <label class="grid gap-1 text-sm">
        测试 Workspace ID
        <Input v-model:value="state.workspaceId.value" inputmode="numeric" placeholder="受控测试空间 ID" />
      </label>
      <Button :disabled="!rule || !state.workspaceId.value.trim()" :loading="state.listingSubmissions.value" @click="state.loadSubmissions(1)">
        <template #icon><RefreshCw :size="16" /></template>
        读取材料
      </Button>
      <Button v-if="canReview" :disabled="!rule || !state.workspaceId.value.trim()" :loading="state.listingAssessments.value" @click="state.loadAssessments(1)">
        <template #icon><RefreshCw :size="16" /></template>
        读取意见
      </Button>
    </div>
    <Alert v-if="state.error.value" type="error" show-icon :message="state.error.value" />
    <Alert v-if="state.listError.value" type="error" show-icon :message="state.listError.value" />

    <section v-for="stage in (['artifact', 'submission', 'assessment'] as const)" :key="stage" v-show="state.requestId(stage)" class="min-w-0 border-y border-border py-3">
      <p class="break-all text-sm">
        {{ { artifact: '原件上传', submission: '材料提交', assessment: '独立意见' }[stage] }}原请求：
        {{ state.requestId(stage) }} · Workspace {{ state.requestWorkspace(stage) }}
        · {{ state.uncertain.value === stage ? '结果待只读核对，请勿重新提交' : '原键已保留' }}
      </p>
      <div class="mt-2 flex flex-wrap gap-2">
        <Button :loading="state.recovering.value" :disabled="state.recovering.value" @click="stage === 'artifact' ? state.recoverArtifact() : stage === 'submission' ? state.recoverSubmission() : state.recoverAssessment()">
          按原请求回查
        </Button>
        <Button
          v-if="stage === 'artifact' ? !!state.artifact.value : stage === 'submission' ? !!state.submission.value : !!state.assessment.value"
          :disabled="state.uploading.value || state.submitting.value || state.assessing.value"
          @click="state.clearResolved(stage)"
        >
          结束核对
        </Button>
      </div>
    </section>

    <section v-if="canEvidence && rule" class="min-w-0 space-y-3 border-t border-border pt-4">
      <h3 class="text-base font-semibold">提交联调材料</h3>
      <p class="text-sm text-muted-foreground">只能上传 PNG、JPEG、PDF，最大 5 MiB。不得上传正文、密钥或未脱敏的账号资料。</p>
      <div class="flex flex-wrap items-center gap-3">
        <input type="file" accept="image/png,image/jpeg,application/pdf" aria-label="联调原件" @change="chooseFile" />
        <Button :disabled="!state.canUpload.value" :loading="state.uploading.value" @click="state.upload()">上传私有原件</Button>
      </div>
      <p v-if="state.artifact.value" class="break-all text-sm">
        原件 {{ state.artifact.value.id }} · SHA-256 {{ state.artifact.value.sha256 }} · {{ state.artifact.value.sizeBytes }} 字节
      </p>
      <div class="grid gap-3 sm:grid-cols-2">
        <label class="grid gap-1 text-sm">已有受控内部观察 ID
          <Input v-model:value="state.observationRunId.value" inputmode="numeric" placeholder="受控成功或异常观察 ID" />
        </label>
        <label class="grid gap-1 text-sm">{{ scene?.deliveryAction === 'handoff' ? '接收客户端应用标识' : scene?.platformKey === 'telegram' ? '机器人数字 ID' : '测试应用身份' }} SHA-256
          <Input v-model:value="state.applicationHash.value" :maxlength="64" placeholder="64 位小写十六进制摘要" />
        </label>
        <label class="grid gap-1 text-sm">证据来源
          <Select v-model:value="state.sourceKind.value" :options="sourceOptions" />
        </label>
        <label class="grid gap-1 text-sm">人工观察
          <Select v-model:value="state.reportedOutcome.value" :options="outcomeOptions.filter((item) =>
            ['rejected', 'unresolved'].includes(item.value)
              || item.value === (scene?.deliveryAction === 'handoff' ? 'handoffReported'
                : scene?.deliveryAction === 'submit' ? 'submissionVisible' : 'draftVisible'))" />
        </label>
        <label class="grid gap-1 text-sm">设备范围
          <Select v-model:value="state.deviceScope.value" :options="deviceOptions" />
        </label>
        <label class="grid gap-1 text-sm">观察时间（本地时间，提交转换为 UTC）
          <Input v-model:value="state.observedAtLocal.value" type="datetime-local" />
        </label>
      </div>
      <label class="grid gap-1 text-sm">材料范围及待核验事项
        <Input.TextArea v-model:value="state.scopeNote.value" :maxlength="500" :rows="3" />
      </label>
      <Button type="primary" :disabled="!state.canSubmit.value" :loading="state.submitting.value" @click="state.submit()">提交材料声明</Button>
      <p v-if="state.submission.value" class="break-all text-sm">已登记材料 {{ state.submission.value.id }}；等待独立核对，不表示平台通过。</p>
    </section>

    <section v-if="rule" class="min-w-0 space-y-3 border-t border-border pt-4">
      <h3 class="text-base font-semibold">材料历史</h3>
      <Table :columns="submissionColumns" :data-source="state.submissions.value" :loading="state.listingSubmissions.value" :pagination="false" :scroll="{ x: 1050 }" row-key="id">
        <template #bodyCell="{ column, record }">
          <span v-if="column.key === 'observation'" class="break-all">{{ record.observationType }} {{ record.observationRunId }} / {{ record.attemptId }}</span>
          <Tag v-else-if="column.key === 'outcome'">{{ record.reportedOutcome }}</Tag>
          <span v-else-if="column.key === 'artifact'" class="break-all">{{ record.sourceKind }} / {{ record.artifactSha256 }}</span>
          <Button v-else-if="column.key === 'action' && canReview" type="link" @click="state.selectedSubmissionId.value = record.id">核对</Button>
        </template>
      </Table>
      <Pagination :current="state.submissionPage.value" :page-size="20" :total="state.submissionTotal.value" :show-size-changer="false" class="text-right" @change="state.loadSubmissions($event)" />
    </section>

    <section v-if="canReview && rule" class="min-w-0 space-y-3 border-t border-border pt-4">
      <h3 class="text-base font-semibold">独立核对</h3>
      <p class="text-sm text-muted-foreground">选择本页材料并读回原件。一个意见只针对一个范围；系统会复核评审人与上传人、提交人和执行操作者的职责分离。</p>
      <p class="break-all text-sm">所选材料 ID：{{ state.selectedSubmissionId.value || '未选择' }}</p>
      <Alert
        v-if="state.selectedSubmission.value && (state.selectedSubmission.value.ruleHash !== rule.ruleHash || state.selectedSubmission.value.ruleVersion !== rule.version || state.selectedSubmission.value.sceneVersion !== scene?.version)"
        type="warning"
        show-icon
        message="所选材料属于旧场景或规则 CAS，仅可查询历史，不能作为当前版本的新核对意见。"
      />
      <Button :disabled="!state.selectedSubmissionId.value" :loading="state.downloading.value" @click="state.downloadSelected()">下载并核验原件</Button>
      <Checkbox :checked="!!state.reviewedSubmissionId.value && state.reviewedSubmissionId.value === state.selectedSubmissionId.value" :disabled="state.downloadedSubmissionId.value !== state.selectedSubmissionId.value" @change="state.confirmReview($event.target.checked)">
        我已检查所选原件与材料声明
      </Checkbox>
      <div class="grid gap-3 sm:grid-cols-2">
        <label class="grid gap-1 text-sm">核对范围
          <Select v-model:value="state.assessmentScope.value" :options="scopeOptions" />
        </label>
        <label class="grid gap-1 text-sm">该范围意见
          <Select v-model:value="state.assessmentDecision.value" :options="decisionOptions" />
        </label>
      </div>
      <label class="grid gap-1 text-sm">核对依据、矛盾与局限（不录入正文、凭据、原始回执）
        <Input.TextArea v-model:value="state.assessmentReason.value" :maxlength="500" :rows="3" />
      </label>
      <Button type="primary" :disabled="!state.canAssess.value" :loading="state.assessing.value" @click="state.assess()">登记独立意见</Button>
      <p v-if="state.assessment.value" class="break-all text-sm">意见 {{ state.assessment.value.id }} · {{ state.assessment.value.decision }}；未改变规则状态。</p>
      <h4 class="text-sm font-semibold">核对历史</h4>
      <Table :columns="assessmentColumns" :data-source="state.assessments.value" :loading="state.listingAssessments.value" :pagination="false" :scroll="{ x: 1000 }" row-key="id">
        <template #bodyCell="{ column, record }">
          <span v-if="column.key === 'decision'">{{ record.scope }} / {{ record.decision }}</span>
        </template>
      </Table>
      <Pagination :current="state.assessmentPage.value" :page-size="20" :total="state.assessmentTotal.value" :show-size-changer="false" class="text-right" @change="state.loadAssessments($event)" />
    </section>
  </section>
</template>
