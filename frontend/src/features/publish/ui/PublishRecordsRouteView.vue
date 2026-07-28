<script setup lang="ts">
import { inject } from "vue";
import { appMessage as message } from "@/shared/lib/notification";

import PublishRecordsPageView from "./PublishRecordsPageView.vue";
import { usePublishRecordsRuntime } from "../model/runtime/usePublishRecordsRuntime";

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
</template>
