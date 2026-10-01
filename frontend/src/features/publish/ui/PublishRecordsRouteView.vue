<script setup lang="ts">
import { inject, ref } from "vue";
import { ClipboardList } from "lucide-vue-next";
import { AppButton, AppModal } from "@/shared/ui";
import { appMessage as message } from "@/shared/lib/notification";

import PublishRecordsPageView from "./PublishRecordsPageView.vue";
import { usePublishRecordsRuntime } from "../model/runtime/usePublishRecordsRuntime";
import LegacyPublishReconciliationPanel from "./LegacyPublishReconciliationPanel.vue";
const legacyOpen = ref(false);

const refreshShellSession = inject("refreshShellSession", async () => {});

const {
  activeRecordKind,
  closeDeleteConfirm,
  confirmDeleteRecords,
  currentEmptyDescription,
  currentRecords,
  currentRecordsCount,
  deleteBusy,
  deleteConfirmDescription,
  deleteConfirmMeta,
  deleteConfirmTitle,
  openRecord,
  recordKindTabs,
  recordStatusColor,
  removeCurrentRecords,
  removeRecord,
  state,
} = usePublishRecordsRuntime({
  refreshShellSession,
  notify: message,
});
</script>

<template>
  <div class="mb-3 flex justify-end">
    <AppButton :icon="ClipboardList" @click="legacyOpen = true">历史发送核对</AppButton>
  </div>
  <PublishRecordsPageView
    v-model:active-record-kind="activeRecordKind"
    :current-empty-description="currentEmptyDescription"
    :current-records="currentRecords"
    :current-records-count="currentRecordsCount"
    :delete-busy="deleteBusy"
    :delete-confirm-description="deleteConfirmDescription"
    :delete-confirm-meta="deleteConfirmMeta"
    :delete-confirm-title="deleteConfirmTitle"
    :record-kind-tabs="recordKindTabs"
    :record-status-color="recordStatusColor"
    :state="state"
    @close-delete-confirm="closeDeleteConfirm"
    @confirm-delete-records="confirmDeleteRecords"
    @open-record="openRecord"
    @remove-current-records="removeCurrentRecords"
    @remove-record="removeRecord"
  />
  <AppModal v-model:open="legacyOpen" title="历史发送核对" size="xl" :footer="null">
    <LegacyPublishReconciliationPanel v-if="legacyOpen" />
  </AppModal>
</template>
