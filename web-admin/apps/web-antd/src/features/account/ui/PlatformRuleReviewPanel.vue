<script setup lang="ts">
import type { PlatformRule, SocialPlatformScene } from '../api/social-platform.api';

import { toRef } from 'vue';
import {
  Alert,
  Button,
  Input,
  Pagination,
  Select,
  Table,
  Tag,
} from 'ant-design-vue';
import { RefreshCw } from 'lucide-vue-next';

import { usePlatformRuleReviewRuntime } from '../model/usePlatformRuleReviewRuntime';
import { usePlatformRuleReviewSubmissionRuntime } from '../model/usePlatformRuleReviewSubmissionRuntime';

const props = defineProps<{
  scene: null | SocialPlatformScene;
  rule: null | PlatformRule;
  canRead: boolean;
  canReview: boolean;
  canEdit: boolean;
}>();
const state = usePlatformRuleReviewRuntime(
  toRef(props, 'scene'),
  toRef(props, 'rule'),
  toRef(props, 'canRead'),
  toRef(props, 'canReview'),
);
const submission = usePlatformRuleReviewSubmissionRuntime(
  toRef(props, 'scene'),
  toRef(props, 'rule'),
  state.workspaceId,
  state.gate,
  toRef(props, 'canRead'),
  toRef(props, 'canEdit'),
);
const columns = [
  { title: '时间', dataIndex: 'createTime', key: 'createTime', width: 190 },
  { title: '决定', key: 'decision', width: 160 },
  { title: '评审人', dataIndex: 'reviewerUserId', key: 'reviewerUserId', width: 130 },
  { title: '依据', key: 'references', width: 280 },
  { title: '理由', dataIndex: 'reason', key: 'reason', width: 320 },
];
const unverifiedLabels: Record<string, string> = {
  applicationAuthorization: '应用权限与账号授权',
  accountIdentity: '真实账号身份',
  realMediaAndFields: '真实媒体、字段与声明',
  failureAndUnknownResult: '失败、超时与结果未知',
  workerDeploymentCoverage: 'Worker 部署覆盖',
  independentFinalApproval: '独立最终批准',
  canaryAndCompatibleRollback: '灰度与兼容回滚',
};
const materialScopeLabels: Record<string, string> = {
  accountIdentity: '账号身份',
  applicationAuthorization: '应用授权',
  fieldsAndMedia: '字段与媒体',
  failureOrUnknown: '失败或结果未知',
  workerDeployment: 'Worker 部署范围',
};
const materialDecisionLabels: Record<string, string> = {
  corroborated: '支持声明',
  contradicted: '与声明矛盾',
  inconclusive: '无法判断',
};
</script>

<template>
  <section class="min-w-0 space-y-4">
    <Alert
      type="info"
      show-icon
      message="这里只追加独立评审意见。推荐审批也不是正式验证、最终批准、灰度或规则生效。"
    />
    <p v-if="!rule" class="text-sm text-muted-foreground">
      请先在规则版本页选择明确版本。
    </p>
    <Alert
      v-else-if="rule.status !== 'draft'"
      type="warning"
      show-icon
      message="所选版本不是草稿；只能查看历史，不能追加评审。"
    />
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
        评审意见
        <Select
          v-model:value="state.decision.value"
          :disabled="!canReview || !!state.requestId.value"
          :options="[
            { value: 'needsEvidence', label: '需要补证据' },
            { value: 'recommendApproval', label: '建议后续审批（不生效）' },
          ]"
        />
      </label>
    </div>
    <p v-if="rule" class="break-all text-xs text-muted-foreground">
      {{ rule.sceneKey }} · 版本 {{ rule.versionNo }} · CAS {{ rule.version }} ·
      {{ rule.ruleHash }}
    </p>
    <section v-if="rule?.status === 'inReview'" class="space-y-2 border-t border-border pt-4">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <h3 class="text-sm font-semibold">审核中证据卷宗</h3>
        <Button
          :disabled="!canRead || !state.workspaceId.value || state.dossierLoading.value"
          :loading="state.dossierLoading.value"
          @click="state.loadDossier()"
        >
          <template #icon><RefreshCw :size="16" /></template>
          读取卷宗
        </Button>
      </div>
      <Alert v-if="state.dossierError.value" type="error" show-icon :message="state.dossierError.value" />
      <template v-if="state.dossier.value">
        <p class="break-all text-sm">
          转移 {{ state.dossier.value.transition.id }} · 原 CAS
          {{ state.dossier.value.transition.ruleVersionBefore }} · 当前 CAS
          {{ state.dossier.value.currentRuleVersion }} · 评审
          {{ state.dossier.value.transition.reviewId }}
        </p>
        <Alert
          v-if="!state.dossier.value.sourceReviewLinked || !state.dossier.value.currentSnapshotMatches"
          type="error"
          show-icon
          message="原评审引用或当前规则对照不一致，不能据此继续审核；请核对转移事件与规则版本。"
        />
        <p v-if="!state.dossier.value.originalMaterialOpinions.length" class="text-sm text-muted-foreground">
          原 CAS 下没有可追溯的材料意见。
        </p>
        <div v-else class="flex flex-wrap gap-x-5 gap-y-2 text-sm">
          <p v-for="item in state.dossier.value.originalMaterialOpinions" :key="`${item.scope}:${item.decision}`">
            {{ materialScopeLabels[item.scope] ?? item.scope }} ·
            {{ materialDecisionLabels[item.decision] ?? item.decision }}：
            {{ item.submissionCount }} 份材料
          </p>
        </div>
        <Alert
          type="warning"
          show-icon
          message="这只是转移前的材料索引；尚须独立核验原件出处、有效期、应用/账号权限、真实媒体、失败结果与全部 Worker 覆盖。不授予验证、灰度或发送资格。"
        />
      </template>
    </section>
    <section v-if="rule?.status === 'draft'" class="space-y-2 border-t border-border pt-4">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <h3 class="text-sm font-semibold">当前规则证据复核</h3>
        <Button
          :disabled="!canRead || !rule || !state.workspaceId.value || state.gateLoading.value"
          :loading="state.gateLoading.value"
          @click="state.loadGate()"
        >
          <template #icon><RefreshCw :size="16" /></template>
          读取快照
        </Button>
      </div>
      <Alert v-if="state.gateError.value" type="error" show-icon :message="state.gateError.value" />
      <template v-if="state.gate.value">
        <div class="flex flex-wrap gap-2 text-sm">
          <Tag :color="state.gate.value.reviewCurrent ? 'green' : 'orange'">
            最近评审：{{ state.gate.value.reviewCurrent ? '同版本建议' : state.gate.value.latestReviewId ? '未形成当前建议' : '无记录' }}
          </Tag>
          <Tag :color="state.gate.value.officialReferenceLinked ? 'green' : 'default'">
            官方资料：{{ state.gate.value.officialReferenceLinked ? '引用匹配' : '待核对' }}
          </Tag>
          <Tag :color="state.gate.value.offlineRunLinked ? 'green' : 'default'">
            离线样例：{{ state.gate.value.offlineRunLinked ? '引用匹配' : '待核对' }}
          </Tag>
          <Tag v-if="scene?.deliveryAction === 'saveDraft'" :color="state.gate.value.controlledDraftReceiptLinked ? 'green' : 'default'">
            草稿回执：{{ state.gate.value.controlledDraftReceiptLinked ? '内部关联匹配' : '待核对' }}
          </Tag>
          <Tag v-if="scene?.deliveryAction === 'handoff'" :color="state.gate.value.controlledHandoffReceiptLinked ? 'green' : 'default'">
            用户交接报告 {{ state.gate.value.controlledHandoffReceiptLinked ? '内部关联匹配' : '待核对' }}
          </Tag>
          <Tag v-if="scene?.deliveryAction === 'submit'" :color="state.gate.value.controlledSubmissionReceiptLinked ? 'green' : 'default'">
            投稿受理：{{ state.gate.value.controlledSubmissionReceiptLinked ? '内部关联匹配' : '待核对' }}
          </Tag>
          <Tag :color="state.gate.value.localAdapterDeclared ? 'green' : 'orange'">
            本实例适配器：{{ state.gate.value.localAdapterDeclared ? '声明匹配' : '能力缺口' }}
          </Tag>
          <Tag v-if="state.gate.value.sceneDisabled || state.gate.value.emergencyDisabled" color="red">
            场景已停用
          </Tag>
        </div>
        <p class="text-xs text-muted-foreground">
          最近评审 {{ state.gate.value.latestReviewId || '无' }} · 当前规则 {{ state.gate.value.ruleStatus }} ·
          生效指针 {{ state.gate.value.currentRuleBundleId || '无' }} · 本实例适配器版本
          {{ state.gate.value.localAdapterVersion ?? '未部署' }}
        </p>
        <p v-if="state.gate.value.localMissingCapabilities.length" class="break-words text-xs text-muted-foreground">
          代码能力缺口：{{ state.gate.value.localMissingCapabilities.join('、') }}
        </p>
        <section class="border-t border-border pt-3">
          <h4 class="text-sm font-semibold">当前 CAS 的独立材料意见</h4>
          <p v-if="!state.gate.value.materialOpinionCounts.length" class="mt-2 text-sm text-muted-foreground">
            尚无同版本独立材料意见。
          </p>
          <div v-else class="mt-2 flex flex-wrap gap-x-5 gap-y-2 text-sm">
            <p v-for="item in state.gate.value.materialOpinionCounts" :key="`${item.scope}:${item.decision}`">
              {{ materialScopeLabels[item.scope] ?? item.scope }} ·
              {{ materialDecisionLabels[item.decision] ?? item.decision }}：
              {{ item.submissionCount }} 份材料
            </p>
          </div>
          <p class="mt-2 text-xs text-muted-foreground">
            数量按材料去重；同一材料可以有相反意见。只统计当前 Workspace 和规则 CAS，不核实供应商出处、证据时效或是否满足上线条件。
          </p>
        </section>
        <Alert
          type="warning"
          show-icon
          :message="`仍须独立验收：${state.gate.value.unverifiedScopes.map((item) => unverifiedLabels[item] ?? item).join('、')}。该快照不授予生效或发送资格。`"
        />
      </template>
    </section>
    <section v-if="canEdit || submission.requestId.value" class="space-y-3 border-t border-border pt-4">
      <h3 class="text-sm font-semibold">提交规则审核</h3>
      <p class="text-sm text-muted-foreground">
        需先读取当前证据快照。提交后草稿被冻结为审核中；不批准验证、不设置生效指针，也不开放发送。
      </p>
      <label v-if="canEdit" class="grid gap-1 text-sm">
        提交原因
        <Input.TextArea v-model:value="submission.reason.value" :rows="2" :maxlength="500" :disabled="!!submission.requestId.value" />
      </label>
      <div class="flex flex-wrap gap-2">
        <Button
          v-if="canEdit"
          :disabled="!submission.canSubmit.value"
          :loading="submission.submitting.value"
          @click="submission.submit()"
        >
          进入审核中
        </Button>
        <Button
          v-if="submission.requestId.value"
          :loading="submission.recovering.value"
          @click="submission.recover()"
        >
          按原请求回查
        </Button>
        <Button
          v-if="submission.result.value && submission.requestId.value"
          @click="submission.clearResolved()"
        >
          结束本次核对
        </Button>
      </div>
      <Alert
        v-if="submission.requestId.value && !submission.result.value"
        type="warning"
        show-icon
        :message="`原请求 ${submission.requestId.value} · Workspace ${submission.requestWorkspace.value}；结果不明时不要换键重提。`"
      />
      <Alert v-if="submission.error.value" type="error" show-icon :message="submission.error.value" />
      <Alert
        v-if="submission.result.value"
        type="info"
        show-icon
        :message="`转移 ${submission.result.value.id} 已进入审核中；请刷新规则列表确认状态。尚未获准灰度或发送。`"
      />
    </section>
    <div class="grid gap-4 border-t border-border pt-4 lg:grid-cols-3">
      <section class="min-w-0 space-y-2">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h3 class="text-sm font-semibold">查阅资料</h3>
          <Button :disabled="!rule" :loading="state.loading.value" @click="state.loadEvidence(1)">
            <template #icon><RefreshCw :size="16" /></template>
            读取
          </Button>
        </div>
        <Select
          v-model:value="state.evidenceIds.value"
          mode="multiple"
          class="w-full"
          :max-tag-count="1"
          :disabled="!canReview || !!state.requestId.value"
          placeholder="选当前页的同版本资料（最多 16 条）"
          :options="state.evidence.value.map((item) => ({
            value: item.id,
            label: `${item.id} · ${item.sourceType} · ${item.conflicts ? '有冲突' : '无冲突'}`,
          }))"
        />
        <Pagination
          v-if="state.evidenceTotal.value > 20"
          size="small"
          :current="state.evidencePage.value"
          :page-size="20"
          :total="state.evidenceTotal.value"
          :show-size-changer="false"
          @change="state.loadEvidence($event)"
        />
      </section>
      <section class="min-w-0 space-y-2">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h3 class="text-sm font-semibold">离线检查</h3>
          <Button :disabled="!rule" :loading="state.loading.value" @click="state.loadOffline(1)">
            <template #icon><RefreshCw :size="16" /></template>
            读取
          </Button>
        </div>
        <Select
          v-model:value="state.offlineRunId.value"
          class="w-full"
          allow-clear
          :disabled="!canReview || !!state.requestId.value"
          placeholder="选择同版本记录"
          :options="state.offlineRuns.value.map((item) => ({
            value: item.id,
            label: `${item.id} · ${item.result.passed ? '离线通过' : '未通过'} · ${item.result.mediaChecked && item.result.projectionChecked ? '含媒体/投影' : '范围不足'}`,
          }))"
        />
        <Pagination
          v-if="state.offlineTotal.value > 20"
          size="small"
          :current="state.offlinePage.value"
          :page-size="20"
          :total="state.offlineTotal.value"
          :show-size-changer="false"
          @change="state.loadOffline($event)"
        />
      </section>
      <section class="min-w-0 space-y-2">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h3 class="text-sm font-semibold">{{ scene?.deliveryAction === 'handoff' ? '用户交接报告' : scene?.deliveryAction === 'submit' ? '受控投稿受理回执' : '受控草稿回执' }}</h3>
          <Button
            :disabled="!rule || !state.workspaceId.value"
            :loading="state.loading.value"
            @click="state.loadReceipts(1)"
          >
            <template #icon><RefreshCw :size="16" /></template>
            读取
          </Button>
        </div>
        <Select
          v-model:value="state.controlledReceiptRunId.value"
          class="w-full"
          allow-clear
          :disabled="!canReview || !!state.requestId.value"
          placeholder="选择同空间/同版本回执"
          :options="state.receipts.value.map((item) => ({
            value: item.id,
            label: `${item.id} · Attempt ${item.evidence.attemptId} · ${scene?.deliveryAction === 'handoff' ? '用户交接' : scene?.deliveryAction === 'submit' ? '投稿受理' : '草稿关联'}`,
          }))"
        />
        <Pagination
          v-if="state.receiptTotal.value > 20"
          size="small"
          :current="state.receiptPage.value"
          :page-size="20"
          :total="state.receiptTotal.value"
          :show-size-changer="false"
          @change="state.loadReceipts($event)"
        />
      </section>
    </div>
    <Alert v-if="scene?.deliveryAction === 'submit'" type="warning" show-icon
      message="投稿受理仅用于评审引用；审核结论和正式规则验证须另行核验，不能沿用草稿验证链。" />
    <Alert v-if="state.listError.value" type="error" show-icon :message="state.listError.value" />
    <div v-if="state.decision.value === 'recommendApproval'" class="grid gap-3 border-t border-border pt-4 sm:grid-cols-2">
      <label class="grid gap-1 text-sm">
        应用权限与真实账号范围
        <Input.TextArea v-model:value="state.assessment.value.applicationScope" :rows="2" :maxlength="500" :disabled="!!state.requestId.value" />
      </label>
      <label class="grid gap-1 text-sm">
        真实媒体及格式边界
        <Input.TextArea v-model:value="state.assessment.value.mediaBoundary" :rows="2" :maxlength="500" :disabled="!!state.requestId.value" />
      </label>
      <label class="grid gap-1 text-sm">
        失败、超时与未知结果核验
        <Input.TextArea v-model:value="state.assessment.value.failureCases" :rows="2" :maxlength="500" :disabled="!!state.requestId.value" />
      </label>
      <label class="grid gap-1 text-sm">
        Worker 与部署范围
        <Input.TextArea v-model:value="state.assessment.value.deploymentCoverage" :rows="2" :maxlength="500" :disabled="!!state.requestId.value" />
      </label>
      <p class="text-sm text-muted-foreground sm:col-span-2">
        上述为人工核验声明；存在未解决缺口时请选择“需要补证据”。服务端还会核对引用和职责分离。
      </p>
    </div>
    <label class="grid gap-1 text-sm">
      评审理由
      <Input.TextArea
        v-model:value="state.reason.value"
        :rows="2"
        :maxlength="500"
        :disabled="!canReview || !!state.requestId.value"
      />
    </label>
    <div class="flex flex-wrap gap-2">
      <Button
        v-if="canReview"
        type="primary"
        :loading="state.recording.value"
        :disabled="!state.canRecord.value"
        @click="state.record()"
      >
        登记评审意见
      </Button>
      <Button
        v-if="state.requestId.value"
        :loading="state.recovering.value"
        @click="state.recover()"
      >
        按原请求回查
      </Button>
      <Button
        v-if="state.recorded.value && state.requestId.value"
        @click="state.clearResolvedRequest()"
      >
        结束本次核对
      </Button>
    </div>
    <Alert
      v-if="state.uncertain.value"
      type="warning"
      show-icon
      :message="`结果待核对：原请求 ${state.requestId.value}，空间 ${state.requestWorkspaceId.value}。请勿换新请求重复提交。`"
    />
    <Alert v-if="state.error.value" type="error" show-icon :message="state.error.value" />
    <Alert
      v-if="state.recorded.value"
      type="success"
      show-icon
      :message="`评审 ${state.recorded.value.id} 已登记；${state.recorded.value.decision === 'recommendApproval' ? '仅建议后续审批' : '需要补充证据'}，规则未生效。`"
    />
    <div class="flex flex-wrap items-center justify-between gap-2 border-t border-border pt-4">
      <h3 class="text-sm font-semibold">本空间所选规则的评审历史</h3>
      <Button
        :disabled="!rule || !state.workspaceId.value"
        :loading="state.listing.value"
        @click="state.loadReviews(1)"
      >
        <template #icon><RefreshCw :size="16" /></template>
        读取历史
      </Button>
    </div>
    <Table
      :columns="columns"
      :data-source="state.reviews.value"
      :loading="state.listing.value"
      :pagination="false"
      :scroll="{ x: 1080 }"
      row-key="id"
    >
      <template #bodyCell="{ column, record }">
        <Tag v-if="column.key === 'decision'" :color="record.decision === 'needsEvidence' ? 'orange' : 'default'">
          {{ record.decision === 'needsEvidence' ? '补证据' : '建议审批' }}
        </Tag>
        <span v-else-if="column.key === 'references'" class="break-all text-xs">
          离线 {{ record.offlineRunId || '无' }} / 受控回执
          {{ record.controlledReceiptRunId || '无' }} / 资料
          {{ record.evidenceIds.join('、') || '无' }}
        </span>
      </template>
      <template #expandedRowRender="{ record }">
        <dl class="grid min-w-0 gap-2 text-xs sm:grid-cols-2">
          <div><dt class="text-muted-foreground">规则摘要 / CAS</dt><dd class="break-all">{{ record.ruleHash }} / {{ record.ruleVersion }} / {{ record.sceneVersion }}</dd></div>
          <div><dt class="text-muted-foreground">应用权限</dt><dd class="break-words">{{ record.assessment?.applicationScope || '未填写' }}</dd></div>
          <div><dt class="text-muted-foreground">媒体边界</dt><dd class="break-words">{{ record.assessment?.mediaBoundary || '未填写' }}</dd></div>
          <div><dt class="text-muted-foreground">失败场景</dt><dd class="break-words">{{ record.assessment?.failureCases || '未填写' }}</dd></div>
          <div><dt class="text-muted-foreground">部署范围</dt><dd class="break-words">{{ record.assessment?.deploymentCoverage || '未填写' }}</dd></div>
          <div><dt class="text-muted-foreground">开放缺口</dt><dd class="break-words">{{ record.assessment?.openGaps || '无记录' }}</dd></div>
        </dl>
      </template>
    </Table>
    <Pagination
      v-if="state.reviewTotal.value"
      class="text-right"
      :current="state.reviewPage.value"
      :page-size="20"
      :total="state.reviewTotal.value"
      :show-size-changer="false"
      @change="state.loadReviews($event)"
    />
  </section>
</template>
