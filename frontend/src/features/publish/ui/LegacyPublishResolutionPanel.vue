<script setup lang="ts">
import { RefreshCw, ClipboardCheck } from "lucide-vue-next";
import { AppAlert, AppButton, AppInput, AppSelect, AppTextarea } from "@/shared/ui";
import type { LegacyPublishRecordKind } from "../api/legacy-publish.api";
import { useLegacyPublishResolutionRuntime } from "../model/runtime/useLegacyPublishResolutionRuntime";

const props = defineProps<{ recordKind: LegacyPublishRecordKind; recordId: string }>();
const {
  readable, writable, source, confirmation, requestId, loading, busy, error, mutationError,
  outcome, evidenceSource, evidenceReference, note, outcomeOptions, load, recover, prepare, execute, outcomeLabel,
} = useLegacyPublishResolutionRuntime(props);
/** 人工证据来源，不是供应商回执类型。 */
const evidenceOptions = [
  { label: "平台管理后台核对", value: "platformConsole" },
  { label: "平台客服或工单核对", value: "platformSupport" },
  { label: "其他人工证据", value: "otherManual" },
];
</script>

<template>
  <section class="space-y-4" :aria-busy="loading || busy">
    <AppAlert type="warning" show-icon
      message="核对结论不覆盖原记录。用户报告公开不是平台认证；未知结果仍保留限制。已进入核对的旧包不可重新投递。" />
    <AppButton :icon="RefreshCw" :loading="loading" :disabled="!readable || busy" @click="load">刷新原记录</AppButton>
    <AppAlert v-if="error" type="error" :message="error" />
    <template v-if="source">
      <div class="space-y-2">
        <strong>{{ source.recordKind }} · {{ source.recordId }}</strong>
        <p>原状态：{{ source.originalStatus || '缺失' }}{{ source.deleted ? ' · 本地已删除' : '' }}</p>
        <p>{{ source.platformKey || '平台缺失' }} · 账号 {{ source.accountId || '缺失' }} · 作品 {{ source.contentItemId || '缺失' }}</p>
      </div>
      <section v-if="source.latestResolution" class="space-y-2 border-t pt-3" aria-label="最近核对结论">
        <strong>{{ outcomeLabel(source.latestResolution.outcome) }} · 第 {{ source.latestResolution.revisionNo }} 次核对</strong>
        <p v-if="source.latestResolution.evidenceReference">{{ source.latestResolution.evidenceReference }}</p>
        <p v-if="source.latestResolution.note">{{ source.latestResolution.note }}</p>
        <p v-if="source.latestResolution.distributionClaim">
          当前分发占位 {{ source.latestResolution.distributionClaim.claimId }} ·
          {{ source.latestResolution.distributionClaim.status }} ·
          账号 {{ source.latestResolution.distributionClaim.accountId }}
        </p>
        <p v-if="source.latestResolution.distributionClaim?.legacyResolutionId">
          历史效果核对来源 {{ source.latestResolution.distributionClaim.legacyResolutionId }}，未创建新发布任务。
        </p>
        <AppAlert v-if="source.latestResolution.sourceHash !== source.sourceHash" type="warning"
          message="原记录在上次核对后已变化，需要重新审阅；此前释放结论不能用于当前记录。" />
      </section>
      <div v-if="writable" class="grid gap-3 sm:grid-cols-2">
        <label class="grid gap-2">
          <span>本次核对结论</span>
          <AppSelect v-model:value="outcome" :options="outcomeOptions" :disabled="busy" />
        </label>
        <label class="grid gap-2">
          <span>证据来源</span>
          <AppSelect v-model:value="evidenceSource" :options="evidenceOptions" :disabled="busy" />
        </label>
        <label class="grid gap-2 sm:col-span-2">
          <span>证据引用（可选）</span>
          <AppInput v-model:value="evidenceReference" :maxlength="256" :disabled="busy" />
        </label>
        <label class="grid gap-2 sm:col-span-2">
          <span>核对说明</span>
          <AppTextarea v-model:value="note" :rows="3" :maxlength="500" :disabled="busy" />
        </label>
        <AppButton :icon="ClipboardCheck" :loading="busy"
          :disabled="loading || !source.accountId || !source.contentItemId || !source.platformKey" @click="prepare">准备核对确认</AppButton>
      </div>
      <AppAlert v-if="!source.noEffectAvailable" type="info"
        message="此记录不能按从未投递解除限制。可登记草稿、公开报告或未知结论，发送资格保持受限。" />
    </template>
    <AppAlert v-if="mutationError" type="error" :message="mutationError" />
    <section v-if="requestId" class="space-y-3 border-t pt-4" aria-label="本次历史核对确认">
      <template v-if="confirmation">
        <strong>{{ confirmation.status === 'succeeded' ? '核对已记录' : '确认本次核对' }}</strong>
        <p>{{ confirmation.recordKind }} · {{ confirmation.recordId }} · {{ confirmation.platformKey }} · 账号 {{ confirmation.accountId }}</p>
        <p>{{ outcomeLabel(confirmation.outcome) }} · 原意图状态 {{ confirmation.status }}</p>
        <p v-if="confirmation.evidenceReference">{{ confirmation.evidenceReference }}</p>
        <p v-if="confirmation.note">{{ confirmation.note }}</p>
        <p>确认截止：{{ confirmation.expiresAt }}</p>
        <AppButton v-if="confirmation.status !== 'succeeded'" type="primary" :loading="busy"
          :disabled="!writable || !['awaitingConfirmation', 'pendingConfirmation', 'approved'].includes(confirmation.status)"
          @click="execute">确认记录核对结论</AppButton>
        <AppButton v-else-if="['draftSaved', 'publicationReported'].includes(confirmation.outcome)"
          :icon="ClipboardCheck" :loading="busy" :disabled="!writable || loading" @click="execute">
          核对并补齐历史分发占位
        </AppButton>
      </template>
      <AppButton :icon="RefreshCw" :disabled="busy || !writable" @click="recover">恢复原核对意图</AppButton>
    </section>
  </section>
</template>
