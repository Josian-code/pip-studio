<script setup lang="ts">
import { AlertTriangle, CheckCircle2, Clock3 } from "lucide-vue-next";
import { AppAlert, AppButton, AppModal, AppTag } from "@/shared/ui";
import type { AdminChangePreview } from "../api";
import { formatAdminTime, labelOf } from "../model";

defineProps<{
  confirmLoading?: boolean;
  error?: string;
  open: boolean;
  preview?: AdminChangePreview | null;
  title?: string;
}>();

const emit = defineEmits<{
  confirm: [];
  "update:open": [value: boolean];
  cancel: [];
}>();

function valueOf(value: string | null | undefined) {
  return value === null || value === undefined || value === "" ? "未设置" : value;
}
</script>

<template>
  <AppModal
    :open="open"
    :title="title || '确认变更影响'"
    description="提交前请确认字段变化、用户影响和后续处理。预览快照过期或对象版本变化时，需要重新预览。"
    size="lg"
    :confirm-loading="confirmLoading"
    ok-text="确认提交"
    @ok="emit('confirm')"
    @cancel="emit('cancel')"
    @update:open="emit('update:open', $event)"
  >
    <div v-if="error" class="grid gap-4">
      <AppAlert type="error" show-icon full-width :message="error" />
    </div>

    <div v-if="preview" class="grid gap-5">
      <div class="grid grid-cols-2 gap-3 md:grid-cols-4">
        <div class="preview-metric">
          <span>风险等级</span>
          <AppTag :color="preview.riskLevel === 'high' ? 'red' : preview.riskLevel === 'medium' ? 'orange' : 'blue'">
            {{ labelOf(preview.riskLevel) }}
          </AppTag>
        </div>
        <div class="preview-metric"><span>影响渠道</span><strong>{{ preview.affectedChannelCount ?? "未知" }}</strong></div>
        <div class="preview-metric"><span>已有订阅</span><strong>{{ preview.affectedSubscriptionCount ?? "未知" }}</strong></div>
        <div class="preview-metric"><span>需要重建</span><strong>{{ preview.rebuildRequired ? "是" : "否" }}</strong></div>
      </div>

      <AppAlert
        v-if="preview.blockingReasonCodes?.length"
        type="warning"
        show-icon
        full-width
        message="当前预览存在阻断原因，不能直接提交。"
      >
        <template #default>
          <div class="mt-2 flex flex-wrap gap-2">
            <AppTag v-for="code in preview.blockingReasonCodes" :key="code" color="orange">{{ code }}</AppTag>
          </div>
        </template>
      </AppAlert>

      <section>
        <header class="mb-3 flex items-center gap-2 text-sm font-semibold text-studio-text">
          <AlertTriangle class="size-4 text-studio-amber" aria-hidden="true" />
          字段变更
        </header>
        <div v-if="preview.changes?.length" class="overflow-hidden rounded-studioSm border border-studio-line">
          <div v-for="change in preview.changes" :key="change.fieldCode" class="preview-change-row">
            <div class="min-w-0"><strong>{{ change.fieldName }}</strong><small>{{ change.fieldCode }}</small></div>
            <span>{{ valueOf(change.beforeValue) }}</span>
            <span class="preview-arrow">→</span>
            <span class="font-semibold text-studio-text">{{ valueOf(change.afterValue) }}</span>
            <AppTag v-if="change.highRisk" color="red">高风险</AppTag>
          </div>
        </div>
        <div v-else class="rounded-studioSm border border-dashed border-studio-lineStrong px-4 py-6 text-center text-sm text-studio-faint">
          没有检测到字段变化，确认提交后只会刷新对象版本。
        </div>
      </section>

      <div class="flex flex-wrap items-center gap-4 text-xs text-studio-secondary">
        <span class="inline-flex items-center gap-1"><Clock3 class="size-3.5" aria-hidden="true" />预览时间 {{ formatAdminTime(preview.asOfTime) }}</span>
        <span class="inline-flex items-center gap-1"><CheckCircle2 class="size-3.5" aria-hidden="true" />有效期至 {{ formatAdminTime(preview.expiresTime) }}</span>
      </div>
    </div>
    <div v-else class="py-8 text-center text-sm text-studio-faint">正在生成影响预览…</div>

    <template #footer>
      <AppButton :disabled="confirmLoading" @click="emit('cancel')">返回修改</AppButton>
      <AppButton
        type="primary"
        :disabled="!preview || Boolean(preview.blockingReasonCodes?.length)"
        :loading="confirmLoading"
        @click="emit('confirm')"
      >
        确认提交
      </AppButton>
    </template>
  </AppModal>
</template>

<style scoped>
.preview-metric { min-height: 72px; display: grid; align-content: center; gap: 7px; padding: 12px 14px; border: 1px solid var(--studio-ui-line, #e5e7eb); border-radius: 8px; background: #fafbfc; }
.preview-metric span { color: var(--studio-ui-text-secondary, #6b7280); font-size: 12px; }
.preview-metric strong { color: var(--studio-ui-text, #1d1d1f); font-size: 18px; line-height: 22px; }
.preview-change-row { display: grid; grid-template-columns: minmax(120px, 1fr) minmax(90px, 1fr) 24px minmax(90px, 1fr) auto; gap: 10px; align-items: center; padding: 12px 14px; border-bottom: 1px solid var(--studio-ui-line, #e5e7eb); font-size: 13px; }
.preview-change-row:last-child { border-bottom: 0; }
.preview-change-row > div { display: grid; gap: 2px; }
.preview-change-row small { color: var(--studio-ui-text-faint, #9ca3af); font-size: 11px; }
.preview-change-row > span:not(.preview-arrow) { overflow-wrap: anywhere; color: var(--studio-ui-text-secondary, #6b7280); }
.preview-arrow { color: var(--studio-ui-primary, #2563eb); text-align: center; }
@media (max-width: 680px) {
  .preview-change-row { grid-template-columns: 1fr auto; }
  .preview-change-row > span:nth-child(2) { grid-column: 1 / 2; }
  .preview-change-row .preview-arrow { display: none; }
  .preview-change-row > span:nth-child(4) { grid-column: 2 / 3; grid-row: 2; }
}
</style>
