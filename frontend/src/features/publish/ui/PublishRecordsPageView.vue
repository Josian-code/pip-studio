<script setup lang="ts">
import { Trash2 } from "lucide-vue-next";

import { AppAlert, AppButton, AppConfirmModal, AppEmpty, AppTag } from "@/shared/ui";
import type { PublishRecordItem, PublishRecordsState } from "../model/state";

interface RecordKindTab {
  key: string;
  label: string;
}

defineProps<{
  activeRecordKind: string;
  currentEmptyDescription: string;
  currentRecords: PublishRecordItem[];
  currentRecordsCount: number;
  deleteBusy: boolean;
  deleteConfirmDescription: string;
  deleteConfirmMeta: string;
  deleteConfirmTitle: string;
  recordKindTabs: RecordKindTab[];
  recordStatusColor: (status: unknown) => string;
  state: PublishRecordsState;
}>();

const emit = defineEmits<{
  (event: "close-delete-confirm"): void;
  (event: "confirm-delete-records"): void;
  (event: "open-record", item: PublishRecordItem): void;
  (event: "remove-current-records"): void;
  (event: "remove-record", item: PublishRecordItem): void;
  (event: "update:activeRecordKind", value: string): void;
}>();

function updateDeleteConfirmOpen(open: boolean) {
  if (!open) emit("close-delete-confirm");
}
</script>

<template>
  <div class="list-page-vue" :aria-busy="state.loading">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" />

    <section class="page-panel records-panel-vue">
      <div class="records-panel-head">
        <div class="records-kind-switch" role="tablist" aria-label="发布记录类型">
          <button
            v-for="item in recordKindTabs"
            :key="item.key"
            type="button"
            role="tab"
            :aria-selected="activeRecordKind === item.key"
            :class="{ active: activeRecordKind === item.key }"
            @click="emit('update:activeRecordKind', item.key)"
          >
            {{ item.label }}
          </button>
        </div>
        <AppButton
          class="records-delete-all-btn"
          danger
          :disabled="!currentRecordsCount"
          :loading="state.deletingAll"
          @click="emit('remove-current-records')"
        >
          一键删除
        </AppButton>
      </div>

      <div v-if="currentRecords.length" class="rich-list-vue">
        <article
          v-for="item in currentRecords"
          :key="`${activeRecordKind}-${item.id}`"
          class="rich-row-vue record-row-vue"
        >
          <AppButton
            class="record-delete-btn"
            danger
            size="small"
            title="删除发布记录"
            type="text"
            aria-label="删除发布记录"
            :disabled="state.deletingAll"
            :loading="state.deletingId === item.id"
            @click.stop="emit('remove-record', item)"
          >
            <template #icon><Trash2 /></template>
          </AppButton>
          <div class="rich-row-main record-row-main">
            <strong>{{ item.title }}</strong>
            <span>{{ item.publishedMediaId || "还未推送到微信草稿箱" }}</span>
            <div class="rich-row-meta">
              <AppTag :color="recordStatusColor(item.status)">{{ item.statusLabel || item.status }}</AppTag>
              <span>{{ item.updatedAt }}</span>
            </div>
          </div>
          <div class="rich-row-actions record-row-actions">
            <AppButton type="primary" ghost @click="emit('open-record', item)">查看详情</AppButton>
          </div>
        </article>
      </div>
      <AppEmpty v-else-if="!state.loading" :description="currentEmptyDescription" />
    </section>

    <AppConfirmModal
      :open="state.deleteConfirm.open"
      :confirm-loading="deleteBusy"
      :description="deleteConfirmDescription"
      ok-text="确认删除"
      :target="deleteConfirmMeta"
      target-label="将要删除"
      :title="deleteConfirmTitle"
      @cancel="emit('close-delete-confirm')"
      @confirm="emit('confirm-delete-records')"
      @update:open="updateDeleteConfirmOpen"
    />
  </div>
</template>

<style scoped src="../styles/PublishRecordsPageView.css"></style>
