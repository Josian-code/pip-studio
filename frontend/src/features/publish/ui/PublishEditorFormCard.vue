<script setup lang="ts">
import { ref } from "vue";
import { Trash2, Scissors } from "lucide-vue-next";

import {
  AppAlert,
  AppAutoComplete,
  AppButton,
  AppCard,
  AppForm,
  AppFormItem,
  AppInput,
  AppModal,
  AppTextarea,
  AppUpload,
  AppUploadDragger,
} from "@/shared/ui";

import PublishCoverCropModal from "./PublishCoverCropModal.vue";
import type {
  BeforeUploadHandler,
  PublishAccount,
  PublishEditorFormState,
  PublishEditorUiState,
  PublishRequirements,
  SelectOption,
  UploadListItem,
} from "../types";

interface PublishEditorFormCardProps {
  account?: PublishAccount | null | undefined;
  beforeUploadCover: BeforeUploadHandler;
  coverFileList?: UploadListItem[] | undefined;
  coverCropSourceUrl?: string | undefined;
  coverPreviewStateLabel?: string | undefined;
  coverPreviewUrl?: string | undefined;
  coverPrompt?: string | undefined;
  form: PublishEditorFormState;
  isReadOnlyView?: boolean | undefined;
  publishCardTitle?: string | undefined;
  publishRequirements: PublishRequirements;
  state: PublishEditorUiState;
  titleSelectOptions?: SelectOption[] | undefined;
}

const props = withDefaults(defineProps<PublishEditorFormCardProps>(), {
  account: null,
  coverFileList: () => [],
  coverCropSourceUrl: "",
  coverPreviewStateLabel: "",
  coverPreviewUrl: "",
  coverPrompt: "",
  isReadOnlyView: false,
  publishCardTitle: "",
  titleSelectOptions: () => [],
});

const emit = defineEmits<{
  "clear-cover": [];
  "crop-cover": [file: File];
  "generate-cover": [];
  "regenerate-titles": [];
  "update-form-field": [field: keyof PublishEditorFormState, value: unknown];
  "update:coverPrompt": [value: string];
}>();

const coverCropOpen = ref(false);
const coverPreviewOpen = ref(false);

function handleBeforeUploadCover(file: File) {
  const result = props.beforeUploadCover(file);
  coverCropOpen.value = true;
  return result;
}

function openCoverPreview() {
  if (!props.coverPreviewUrl) return;
  coverPreviewOpen.value = true;
}
</script>

<template>
  <AppCard class="page-panel publish-card-vue" :bordered="false" :title="publishCardTitle">
    <AppAlert
      v-if="!isReadOnlyView && !publishRequirements.ready"
      type="warning"
      show-icon
      :message="publishRequirements.message"
      style="margin-bottom: 16px"
    >
      <template #description>
        当前文章绑定的是
        <strong>{{ publishRequirements.accountName || account?.name || "未绑定公众号" }}</strong>
        ，先补全这个公众号的微信发布配置，再发送到草稿箱。
      </template>
    </AppAlert>

    <AppForm layout="vertical">
      <AppFormItem label="标题">
        <div v-if="isReadOnlyView" class="publish-readonly-field-vue publish-readonly-field-vue--title">
          {{ form.title || "未填写标题" }}
        </div>
        <template v-else>
          <div class="publish-title-row-vue">
            <AppAutoComplete
              v-if="titleSelectOptions.length"
              :value="form.title"
              class="publish-title-input-vue"
              size="large"
              :options="titleSelectOptions"
              placeholder="选择标题，也可以直接改"
              @update:value="emit('update-form-field', 'title', $event)"
            />
            <AppInput
              v-else
              :value="form.title"
              class="publish-title-input-vue"
              size="large"
              placeholder="填写标题"
              @update:value="emit('update-form-field', 'title', $event)"
            />
            <AppButton size="large" :loading="state.generatingTitles" @click="emit('regenerate-titles')">
              {{ state.generatingTitles ? "生成中" : "重新生成" }}
            </AppButton>
          </div>
          <div class="publish-title-meta-vue">
            <div class="publish-title-meta-item-vue">
              <span>公众号</span>
              <strong>{{ account?.name || "未绑定" }}</strong>
            </div>
            <div class="publish-title-meta-item-vue">
              <span>作者</span>
              <strong>{{ account?.wechatAuthor || "未设置" }}</strong>
            </div>
          </div>
          <div v-if="state.generatingTitles" class="publish-title-hint-vue">
            正在生成标题候选，当前页面可以继续编辑。
          </div>
          <div v-else-if="state.titleCandidateError" class="publish-title-hint-vue publish-title-hint-vue--error">
            {{ state.titleCandidateError }}
          </div>
        </template>
      </AppFormItem>

      <AppFormItem label="摘要">
        <div v-if="isReadOnlyView" class="publish-readonly-field-vue publish-readonly-field-vue--summary">
          {{ form.summary || "未填写摘要" }}
        </div>
        <AppTextarea
          v-else
          :value="form.summary"
          class="publish-summary-input-vue"
          size="large"
          :rows="3"
          placeholder="填写摘要"
          @update:value="emit('update-form-field', 'summary', $event)"
        />
      </AppFormItem>

      <AppFormItem label="封面图片">
        <div class="cover-workspace-vue">
          <div v-if="!isReadOnlyView" class="cover-ai-panel-vue">
            <div class="cover-ai-head-vue">
              <div class="cover-ai-copy-vue">
                <strong>AI 生成封面</strong>
                <span>默认会根据当前标题生成 900 × 383 封面；如果你想控一下风格，再补一句说明。</span>
              </div>
              <span class="cover-status-chip-vue">{{ coverPreviewStateLabel }}</span>
            </div>
            <div class="cover-ai-row-vue">
              <AppTextarea
                :value="coverPrompt"
                class="cover-ai-input-vue"
                size="large"
                :rows="3"
                placeholder="可选：补一句风格，比如蓝金科技感、极简商业感、不要人物"
                @update:value="emit('update:coverPrompt', $event)"
              />
              <AppButton size="large" :loading="state.generatingCover" @click="emit('generate-cover')"
                >AI 生成</AppButton
              >
              <AppUpload
                :show-upload-list="false"
                :multiple="false"
                accept="image/*"
                :before-upload="handleBeforeUploadCover"
              >
                <AppButton type="primary" size="large">上传封面</AppButton>
              </AppUpload>
            </div>
          </div>

          <div class="cover-input-panel-vue">
            <div
              v-if="coverPreviewUrl"
              :class="['cover-preview-card-vue', { 'cover-preview-card-vue--readonly': isReadOnlyView }]"
            >
              <div
                v-if="!isReadOnlyView"
                class="cover-drop-preview-shell-vue cover-drop-preview-shell-vue--editable"
                role="button"
                tabindex="0"
                aria-label="查看封面大图"
                @click="openCoverPreview"
                @keydown.enter.prevent="openCoverPreview"
                @keydown.space.prevent="openCoverPreview"
              >
                <img :src="coverPreviewUrl" alt="封面素材预览" class="cover-drop-preview-vue" />
                <button
                  type="button"
                  class="cover-crop-btn-vue"
                  title="裁切封面"
                  aria-label="裁切封面"
                  @click.stop.prevent="coverCropOpen = true"
                >
                  <Scissors />
                </button>
                <button
                  type="button"
                  class="cover-delete-btn-vue"
                  title="删除封面"
                  aria-label="删除封面"
                  @click.stop.prevent="emit('clear-cover')"
                >
                  <Trash2 />
                </button>
              </div>
              <div
                v-else
                class="cover-drop-preview-shell-vue cover-drop-preview-shell-vue--viewable"
                role="button"
                tabindex="0"
                aria-label="查看封面大图"
                @click="openCoverPreview"
                @keydown.enter.prevent="openCoverPreview"
                @keydown.space.prevent="openCoverPreview"
              >
                <img :src="coverPreviewUrl" alt="封面素材预览" class="cover-drop-preview-vue" />
              </div>
            </div>
            <div v-else-if="isReadOnlyView" class="cover-dropzone-vue cover-dropzone-vue--readonly">
              <strong>暂无封面</strong>
              <span>这条发布记录没有保存封面图。</span>
            </div>
            <AppUploadDragger
              v-else
              :file-list="coverFileList"
              :show-upload-list="false"
              :multiple="false"
              accept="image/*"
              :before-upload="handleBeforeUploadCover"
            >
              <div class="cover-dropzone-vue">
                <template v-if="coverPreviewUrl">
                  <div class="cover-drop-preview-shell-vue">
                    <img :src="coverPreviewUrl" alt="封面素材预览" class="cover-drop-preview-vue" />
                  </div>
                </template>
                <template v-else>
                  <strong>封面结果区</strong>
                  <span>AI 生成后会显示在这里。你也可以直接点击或拖拽上传封面图，默认尺寸 900 × 383。</span>
                </template>
              </div>
            </AppUploadDragger>
          </div>
        </div>
      </AppFormItem>
    </AppForm>
  </AppCard>

  <PublishCoverCropModal
    v-if="!isReadOnlyView"
    v-model:open="coverCropOpen"
    :image-url="coverCropSourceUrl || coverPreviewUrl"
    @confirm="emit('crop-cover', $event)"
  />

  <AppModal
    v-model:open="coverPreviewOpen"
    title="封面预览"
    :footer="null"
    centered
    width="min(1120px, calc(100vw - 48px))"
    class="cover-preview-modal-vue"
  >
    <div class="cover-preview-modal-body-vue">
      <img :src="coverPreviewUrl" alt="封面素材预览大图" class="cover-preview-modal-image-vue" />
    </div>
  </AppModal>
</template>
