<script setup lang="ts">
import { ref, watch } from "vue";
import { RefreshCw, ChevronRight, Square, ClipboardCheck } from "lucide-vue-next";
import { AppAlert, AppButton, AppSegmented, AppTextarea } from "@/shared/ui";
import type { LegacyPublishRecord } from "../api/legacy-publish.api";
import { useLegacyPublishReconciliationRuntime } from "../model/runtime/useLegacyPublishReconciliationRuntime";
import LegacyPublishResolutionPanel from "./LegacyPublishResolutionPanel.vue";

const {
  tab, jobs, records, readable, writable, loading, mutationBusy, error, mutationError,
  hasMore, confirmation, requestId, note, load, prepare, recover, execute, linkageLabel, contextIdentity,
} = useLegacyPublishReconciliationRuntime();
const reviewing = ref<LegacyPublishRecord | null>(null);
watch(contextIdentity, () => { reviewing.value = null; }, { flush: "sync" });
/** 历史数据源独立分页，不混用各表游标。 */
const tabs = [
  { label: "旧任务", value: "jobs" }, { label: "旧发布包", value: "package" },
  { label: "旧草稿", value: "draft" }, { label: "旧回执", value: "receipt" },
];
</script>

<template>
  <section class="space-y-4" :aria-busy="loading || mutationBusy">
    <AppAlert type="warning" show-icon
      message="历史状态不证明已公开。停用原任务不等于解除发送限制；需另行核对原包，已执行或未知结果仍须核实平台。" />
    <AppAlert v-if="!readable" type="error" message="当前空间没有发布核对权限" />
    <div class="flex flex-wrap items-center justify-between gap-2">
      <AppSegmented :value="tab" :options="tabs" :disabled="mutationBusy"
        @update:value="tab = $event as typeof tab" />
      <AppButton :icon="RefreshCw" :disabled="!readable || mutationBusy" :loading="loading" @click="load()">刷新</AppButton>
    </div>
    <AppAlert v-if="error" type="error" :message="error" />
    <template v-if="tab === 'jobs'">
      <label v-if="writable" class="grid gap-2">
        <span>停用备注（可选）</span>
        <AppTextarea v-model:value="note" :maxlength="256" :rows="2" :disabled="mutationBusy" />
      </label>
      <article v-for="job in jobs" :key="job.jobId" class="space-y-2 border-b py-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <strong>{{ job.jobType === 'article_publish' ? '旧文章发送' : '旧贴图发送' }} · {{ job.jobId }}</strong>
          <AppButton v-if="writable && job.retirementAvailable" :icon="Square" :disabled="mutationBusy"
            @click="prepare(job)">准备停用</AppButton>
        </div>
        <p>原状态：{{ job.originalStatus }} · 已尝试 {{ job.attempts }} 次{{ job.deleted ? ' · 本地已删除' : '' }}</p>
        <p>{{ linkageLabel(job.linkageStatus) }} · 账号 {{ job.accountId || '缺失' }} · 包 {{ job.packageId || '缺失' }}</p>
        <p v-if="job.startedAt || job.leasePresent || job.resultPresent">
          {{ job.startedAt ? `开始时间：${job.startedAt}` : '' }}
          {{ job.leasePresent ? ' · 有领取/租约线索' : '' }}{{ job.resultPresent ? ' · 有本地结果载荷' : '' }}
        </p>
        <p v-if="job.retirementCommandId">已按确认命令 {{ job.retirementCommandId }} 停用，不代表平台无效果</p>
      </article>
    </template>
    <template v-else>
      <article v-for="record in records" :key="record.recordId" class="space-y-2 border-b py-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <strong>{{ record.title || record.recordId }}</strong>
          <AppButton :icon="ClipboardCheck" :disabled="loading || mutationBusy" @click="reviewing = record">核对结果</AppButton>
        </div>
        <p>原状态：{{ record.originalStatus || '缺失' }}{{ record.deleted ? ' · 本地已删除' : '' }}</p>
        <p>{{ record.platformKey || '平台缺失' }} · 账号 {{ record.accountId || '缺失' }} · 包 {{ record.packageId || '缺失' }}</p>
        <p>作品 {{ record.contentItemId || '缺失' }} · 任务 {{ record.jobId || '未记录' }}</p>
        <p v-if="record.dispatchStartedAt">投递开始标记：{{ record.dispatchStartedAt }}，不证明成功</p>
        <p v-if="record.externalRefId">原外部引用：{{ record.externalRefId }}</p>
        <p v-if="record.attemptPresent || record.draftPresent || record.receiptPresent">
          {{ record.attemptPresent ? '存在尝试记录；' : '' }}{{ record.draftPresent ? '存在草稿记录；' : '' }}
          {{ record.receiptPresent ? '存在回执记录' : '' }}
        </p>
      </article>
    </template>
    <p v-if="!loading && !(tab === 'jobs' ? jobs.length : records.length)">当前页没有历史记录</p>
    <AppButton :icon="ChevronRight" :disabled="loading || mutationBusy || !hasMore" @click="load(true)">下一页</AppButton>
    <section v-if="requestId" class="space-y-3 border-t pt-4" aria-label="原任务停用确认">
      <AppAlert v-if="mutationError" type="error" :message="mutationError" />
      <template v-if="confirmation">
        <strong>{{ confirmation.status === 'succeeded' ? '原任务已停用' : '原任务停用确认' }}</strong>
        <p>任务 {{ confirmation.jobId }} · 账号 {{ confirmation.accountId }}</p>
        <p v-if="confirmation.note">{{ confirmation.note }}</p>
        <p>确认状态：{{ confirmation.status }}</p>
        <p>确认截止：{{ confirmation.expiresAt }}</p>
        <AppButton v-if="confirmation.status !== 'succeeded'" type="primary" :loading="mutationBusy"
          :disabled="!writable || !['awaitingConfirmation', 'pendingConfirmation', 'approved'].includes(confirmation.status)"
          @click="execute">确认停用原任务</AppButton>
      </template>
      <AppButton :icon="RefreshCw" :disabled="mutationBusy || !writable" @click="recover">恢复原停用意图</AppButton>
    </section>
    <section v-if="reviewing && readable" class="space-y-3 border-t pt-4" aria-label="选中历史记录核对">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <strong>历史结果核对</strong>
        <AppButton @click="reviewing = null">关闭核对</AppButton>
      </div>
      <LegacyPublishResolutionPanel :key="`${reviewing.recordKind}:${reviewing.recordId}`"
        :record-kind="reviewing.recordKind" :record-id="reviewing.recordId" />
    </section>
  </section>
</template>
