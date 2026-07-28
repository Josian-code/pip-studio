import { reactive, ref } from "vue";
import { defineStore } from "pinia";

import type { PublishPayload } from "../../lib/publishPayloadState";
import type { PublishRecord, PublishRecordItem, PublishRecordsPayload } from "../../types";

export interface PublishState extends PublishRecord {
  loading: boolean;
  error: string;
  payload: PublishPayload | null;
  submitting: boolean;
  generatingCover: boolean;
  generatingPublishSuggestions: boolean;
  generatingTitles: boolean;
  titleCandidateError: string;
}

export interface PublishForm {
  title: string;
  summary: string;
}

export interface PublishDeleteConfirmState {
  open: boolean;
  mode: string;
  item: PublishRecord | null;
}

export interface PublishRecordsState {
  loading: boolean;
  error: string;
  payload: PublishRecordsPayload | null;
  deletingAll: boolean;
  deletingId: string | number | null;
  deleteConfirm: PublishDeleteConfirmState;
}

function createPublishState(): PublishState {
  return {
    loading: true,
    error: "",
    payload: null,
    submitting: false,
    generatingCover: false,
    generatingPublishSuggestions: false,
    generatingTitles: false,
    titleCandidateError: "",
  };
}

function createPublishForm(): PublishForm {
  return {
    title: "",
    summary: "",
  };
}

function createPublishDeleteConfirmState(): PublishDeleteConfirmState {
  return {
    open: false,
    mode: "",
    item: null,
  };
}

function createPublishRecordsState(): PublishRecordsState {
  return {
    loading: true,
    error: "",
    payload: null,
    deletingAll: false,
    deletingId: null,
    deleteConfirm: createPublishDeleteConfirmState(),
  };
}

export const usePublishConfirmationStore = defineStore("publishConfirmation", () => {
  const publishState = reactive<PublishState>(createPublishState());
  const publishForm = reactive<PublishForm>(createPublishForm());
  const recordsState = reactive<PublishRecordsState>(createPublishRecordsState());
  const recordsActiveRecordKind = ref("article");
  const titleCandidateRows = ref<unknown[]>([]);
  const coverPrompt = ref("");
  const coverCleared = ref(false);

  function resetPublishState() {
    Object.assign(publishState, createPublishState());
    Object.assign(publishForm, createPublishForm());
    titleCandidateRows.value = [];
    coverPrompt.value = "";
    coverCleared.value = false;
  }

  function resetRecordsState() {
    Object.assign(recordsState, createPublishRecordsState());
    recordsActiveRecordKind.value = "article";
  }

  return {
    coverCleared,
    coverPrompt,
    publishForm,
    publishState,
    recordsActiveRecordKind,
    recordsState,
    resetPublishState,
    resetRecordsState,
    titleCandidateRows,
  };
});

export type { PublishRecordItem, PublishRecordsPayload };
