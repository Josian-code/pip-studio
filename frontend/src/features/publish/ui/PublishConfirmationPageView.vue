<script setup lang="ts">
import { AppAlert, AppCard, AppTag, AppWorkspaceLoading } from "@/shared/ui";

import PublishActionBar from "./PublishActionBar.vue";
import PublishEditorFormCard from "./PublishEditorFormCard.vue";
import PublishPreviewCard from "./PublishPreviewCard.vue";
import type { PublishPayload } from "../lib/publishPayloadState";
import type { CoverUploadFileLike } from "../lib/publishCoverSelection";
import type { PublishForm, PublishState } from "../model/state";
import type {
  PublishAccount,
  PublishEditorFormState,
  PublishRequirements,
  SelectOption,
  UploadListItem,
  PublishContentPayload,
} from "../types";

interface PublishContentView extends PublishContentPayload {
  [key: string]: unknown;
}

type PublishPackageView = NonNullable<PublishPayload["publishPackage"]>;

defineProps<{
  account: PublishAccount | null;
  article: PublishContentView | null;
  beforeUploadCover: (file: CoverUploadFileLike) => boolean;
  coverCropSourceUrl: string;
  coverFileList: UploadListItem[];
  coverPreviewStateLabel: string;
  coverPreviewUrl: string;
  coverPrompt: string;
  form: PublishForm;
  isReadOnlyView: boolean;
  publishCardTitle: string;
  publishPackage: PublishPackageView | null;
  publishPreviewDoc: string;
  publishRequirements: PublishRequirements;
  state: PublishState;
  titleSelectOptions: SelectOption[];
}>();

const emit = defineEmits<{
  (event: "apply-cropped-cover", file: File): void;
  (event: "clear-cover"): void;
  (event: "generate-cover"): void;
  (event: "go-back-from-publish"): void;
  (event: "load-title-candidates", options: { manual: boolean }): void;
  (event: "open-publish-settings"): void;
  (event: "submit-publish"): void;
  (event: "update:coverPrompt", value: string): void;
  (event: "update-publish-form-field", field: keyof PublishEditorFormState, value: unknown): void;
}>();

function updatePublishFormField(field: keyof PublishEditorFormState, value: unknown) {
  emit("update-publish-form-field", field, value);
}
</script>

<template>
  <div class="detail-page-vue publish-page-vue">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" />
    <AppWorkspaceLoading v-if="state.loading" />

    <template v-else-if="article">
      <div class="editor-layout-vue">
        <div class="editor-main-vue">
          <PublishEditorFormCard
            :cover-prompt="coverPrompt"
            :account="account"
            :before-upload-cover="beforeUploadCover"
            :cover-crop-source-url="coverCropSourceUrl"
            :cover-file-list="coverFileList"
            :cover-preview-state-label="coverPreviewStateLabel"
            :cover-preview-url="coverPreviewUrl"
            :form="form"
            :is-read-only-view="isReadOnlyView"
            :publish-card-title="publishCardTitle"
            :publish-requirements="publishRequirements"
            :state="state"
            :title-select-options="titleSelectOptions"
            @clear-cover="emit('clear-cover')"
            @crop-cover="emit('apply-cropped-cover', $event)"
            @generate-cover="emit('generate-cover')"
            @regenerate-titles="emit('load-title-candidates', { manual: true })"
            @update:cover-prompt="emit('update:coverPrompt', $event)"
            @update-form-field="updatePublishFormField"
          />
        </div>

        <div class="editor-side-vue">
          <PublishPreviewCard :publish-preview-doc="publishPreviewDoc" />
        </div>
      </div>

      <AppCard class="page-panel" :bordered="false" title="发布包" style="margin-top: 20px">
        <div class="detail-list-vue">
          <div class="detail-row-vue">
            <strong>发布包</strong><span>{{ publishPackage?.publishPackageId || "提交后创建" }}</span>
          </div>
          <div class="detail-row-vue">
            <strong>状态</strong>
            <span>
              <AppTag>{{ publishPackage?.status || "pending" }}</AppTag>
            </span>
          </div>
          <div class="detail-row-vue">
            <strong>类型</strong><span>{{ publishPackage?.packageType || "wechatArticleDraft" }}</span>
          </div>
          <div class="detail-row-vue">
            <strong>Command</strong><span>{{ publishPackage?.commandId || "-" }}</span>
          </div>
        </div>
      </AppCard>

      <PublishActionBar
        :is-read-only-view="isReadOnlyView"
        :publish-requirements="publishRequirements"
        :submitting="state.submitting"
        @back="emit('go-back-from-publish')"
        @open-settings="emit('open-publish-settings')"
        @submit="emit('submit-publish')"
      />
    </template>
  </div>
</template>

<style scoped src="../styles/PublishConfirmationPageView.css"></style>
