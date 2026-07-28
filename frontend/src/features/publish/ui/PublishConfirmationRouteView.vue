<script setup lang="ts">
import { inject } from "vue";
import { appMessage as message } from "@/shared/lib/notification";

import PublishConfirmationPageView from "./PublishConfirmationPageView.vue";
import { usePublishConfirmationRuntime } from "../model/runtime/usePublishConfirmationRuntime";

const refreshShellSession = inject("refreshShellSession", async () => {});
const shellSession = inject("shellSession", null);

const {
  account,
  applyCroppedCover,
  article,
  beforeUploadCover,
  clearCover,
  coverCropSourceUrl,
  coverFileList,
  coverPreviewStateLabel,
  coverPreviewUrl,
  coverPrompt,
  form,
  generateCover,
  goBackFromPublish,
  isReadOnlyView,
  loadTitleCandidates,
  openPublishSettings,
  publishCardTitle,
  publishPackage,
  publishPreviewDoc,
  publishRequirements,
  state,
  submitPublish,
  titleSelectOptions,
  updatePublishFormField,
} = usePublishConfirmationRuntime({
  refreshShellSession,
  shellSession,
  notify: message,
});
</script>

<template>
  <PublishConfirmationPageView
    v-model:cover-prompt="coverPrompt"
    :account="account"
    :article="article"
    :before-upload-cover="beforeUploadCover"
    :cover-crop-source-url="coverCropSourceUrl"
    :cover-file-list="coverFileList"
    :cover-preview-state-label="coverPreviewStateLabel"
    :cover-preview-url="coverPreviewUrl"
    :form="form"
    :is-read-only-view="isReadOnlyView"
    :publish-card-title="publishCardTitle"
    :publish-package="publishPackage"
    :publish-preview-doc="publishPreviewDoc"
    :publish-requirements="publishRequirements"
    :state="state"
    :title-select-options="titleSelectOptions"
    @apply-cropped-cover="applyCroppedCover"
    @clear-cover="clearCover"
    @generate-cover="generateCover"
    @go-back-from-publish="goBackFromPublish"
    @load-title-candidates="loadTitleCandidates"
    @open-publish-settings="openPublishSettings"
    @submit-publish="submitPublish"
    @update-publish-form-field="updatePublishFormField"
  />
</template>
