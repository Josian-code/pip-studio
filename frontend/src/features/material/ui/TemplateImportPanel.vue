<script setup lang="ts">
import { AppButton, AppCard, AppForm, AppFormItem, AppInput, AppUploadDragger } from "@/shared/ui";
import type {
  TemplateBeforeUploadHandler,
  TemplateImportFormState,
  TemplateImportUiState,
  TemplateUploadListItem,
} from "../types";

interface TemplateImportPanelProps {
  beforeTemplateFileUpload: TemplateBeforeUploadHandler;
  importForm: TemplateImportFormState;
  state: TemplateImportUiState;
  templateFileList?: TemplateUploadListItem[] | undefined;
}

withDefaults(defineProps<TemplateImportPanelProps>(), {
  templateFileList: () => [],
});

type TemplateImportField = "templateName" | "category" | "sourceUrl";

const emit = defineEmits<{
  "clear-template-file": [];
  "import-file": [];
  "import-url": [];
  "update-import-field": [field: TemplateImportField, value: unknown];
}>();
</script>

<template>
  <AppCard class="page-panel" :bordered="false" title="导入模板">
    <div class="import-sections">
      <section class="import-section">
        <div class="import-section-head">
          <strong>上传模板文件</strong>
          <span>支持 HTML、Markdown</span>
        </div>
        <AppForm layout="vertical">
          <div class="import-grid">
            <AppFormItem label="模板名称">
              <AppInput
                :value="importForm.templateName"
                size="large"
                placeholder="比如：科技判断型、深夜评论风"
                @update:value="emit('update-import-field', 'templateName', $event)"
              />
            </AppFormItem>
            <AppFormItem label="分类">
              <AppInput
                :value="importForm.category"
                size="large"
                placeholder="用户上传"
                @update:value="emit('update-import-field', 'category', $event)"
              />
            </AppFormItem>
          </div>
          <AppFormItem label="模板文件">
            <AppUploadDragger
              :file-list="templateFileList"
              :multiple="false"
              accept=".html,.htm,.md,.markdown"
              :before-upload="beforeTemplateFileUpload"
              @remove="emit('clear-template-file')"
            >
              <p class="material-upload-icon">HTML / MD</p>
              <p class="material-upload-text">把模板文件拖到这里，或者点击上传</p>
              <p class="material-upload-hint">提取结构、样式、组件和插槽。</p>
            </AppUploadDragger>
          </AppFormItem>
        </AppForm>
        <div class="template-actions">
          <AppButton type="primary" size="large" :loading="state.importingFile" @click="emit('import-file')"
            >上传模板</AppButton
          >
        </div>
      </section>

      <section class="import-section">
        <div class="import-section-head">
          <strong>按链接提取</strong>
          <span>从参考页面提取模板</span>
        </div>
        <AppForm layout="vertical">
          <AppFormItem label="模板链接">
            <AppInput
              :value="importForm.sourceUrl"
              size="large"
              placeholder="https://mp.weixin.qq.com/..."
              @update:value="emit('update-import-field', 'sourceUrl', $event)"
            />
          </AppFormItem>
        </AppForm>
        <div class="template-actions">
          <AppButton size="large" :loading="state.importingUrl" @click="emit('import-url')">提取链接</AppButton>
        </div>
      </section>
    </div>
  </AppCard>
</template>

<style scoped src="../styles/TemplateImportPanel.css"></style>
