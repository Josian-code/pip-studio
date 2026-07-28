<script setup lang="ts">
import { computed } from "vue";
import { Edit3, FileText, Image } from "lucide-vue-next";

import {
  AppButton,
  AppCard,
  AppForm,
  AppFormItem,
  AppInput,
  AppSelect,
  AppSwitch,
  AppTextarea,
  AppUploadDragger,
} from "@/shared/ui";
import type { ArticleComposerPanelProps } from "../types/articleWriterViewTypes";
import type { ArticleFormState } from "../engine/runtime/articleCreationRuntimeTypes";

type ArticleComposerPanelComponentProps = Pick<ArticleComposerPanelProps, "form"> &
  Partial<Omit<ArticleComposerPanelProps, "form">>;

const props = withDefaults(defineProps<ArticleComposerPanelComponentProps>(), {
  creationModeEntries: () => [],
  creatingBlankDraft: false,
  fileList: () => [],
  beforeUpload: () => false,
  clearFiles: () => {},
  hotspotSelectOptions: () => [],
  selectedTemplateCategory: "全部分类",
  templateCategoryOptions: () => [],
  filteredTemplateOptions: () => [],
  wordCountOptions: () => [],
  tailRiskModeOptions: () => [],
  submitting: false,
});

const emit = defineEmits<{
  "create-blank": [];
  "hotspot-change": [...args: unknown[]];
  "hotspot-scroll": [event: Event];
  "open-sticker": [];
  "pick-mode": [mode: string];
  submit: [];
  "template-category-change": [value: unknown];
  "template-change": [value: unknown];
  "update-form-field": [field: keyof ArticleFormState, value: unknown];
}>();

const templateValue = computed(() => `${props.form.templateKind}|${props.form.templateKey}`);
const templateSelectOptions = computed(() =>
  props.filteredTemplateOptions.map((item) => ({
    label: item.label,
    value: item.value,
  }))
);
</script>

<template>
  <div class="article-creator-shell">
    <aside class="article-entry-rail">
      <button type="button" class="article-entry-card active">
        <FileText />
        <strong>公众号文章</strong>
        <span>长文生成、编辑和排版</span>
      </button>
      <button type="button" class="article-entry-card" @click="emit('open-sticker')">
        <Image />
        <strong>公众号贴图</strong>
        <span>图片轮播加短配文</span>
      </button>
    </aside>

    <main class="article-creator-workbench article-creator-main">
      <AppCard class="page-panel article-source-card" :bordered="false" title="创作入口">
        <div class="article-mode-grid">
          <button
            v-for="[key, item] in creationModeEntries"
            :key="key"
            class="article-mode-card"
            :class="{ active: form.sourceType === key }"
            @click="emit('pick-mode', key)"
          >
            <component :is="item.icon" />
            <strong>{{ item.title }}</strong>
            <span>{{ item.desc }}</span>
          </button>
          <button type="button" class="article-mode-card" :disabled="creatingBlankDraft" @click="emit('create-blank')">
            <Edit3 />
            <strong>全新创作</strong>
            <span>不走 AI 规划，直接进入空白编辑页</span>
          </button>
        </div>
      </AppCard>

      <AppCard class="page-panel article-compose-card" :bordered="false" title="素材和设置">
        <AppForm layout="vertical">
          <div v-if="form.sourceType === 'hotspot'" class="step-panel">
            <AppFormItem label="选择热点">
              <AppSelect
                :value="form.hotspotId"
                size="large"
                :options="hotspotSelectOptions"
                placeholder="请选择一条热点"
                show-search
                @update:value="emit('update-form-field', 'hotspotId', $event)"
                @change="(...args) => emit('hotspot-change', ...args)"
                @popup-scroll="emit('hotspot-scroll', $event)"
              />
            </AppFormItem>
          </div>

          <div v-else-if="form.sourceType === 'title'" class="step-panel">
            <div class="form-grid-ant">
              <AppFormItem label="自定义标题" class="span-2">
                <AppInput
                  :value="form.customTitle"
                  size="large"
                  placeholder="比如：算力市场又热起来了，但真正缺的不是 GPU 而是确定性"
                  @update:value="emit('update-form-field', 'customTitle', $event)"
                />
              </AppFormItem>
              <AppFormItem label="关键词 / 要点" class="span-2">
                <AppInput
                  :value="form.keywords"
                  size="large"
                  placeholder="AI, Agent, 企业服务"
                  @update:value="emit('update-form-field', 'keywords', $event)"
                />
              </AppFormItem>
            </div>
          </div>

          <div v-else-if="form.sourceType === 'link'" class="step-panel">
            <div class="form-grid-ant">
              <AppFormItem label="阅读链接" class="span-2">
                <AppInput
                  :value="form.sourceUrl"
                  size="large"
                  placeholder="https://..."
                  @update:value="emit('update-form-field', 'sourceUrl', $event)"
                />
              </AppFormItem>
              <AppFormItem label="标题（可选）" class="span-2">
                <AppInput
                  :value="form.customTitle"
                  size="large"
                  placeholder="如果你想指定最后成文角度，可以在这里补一句标题"
                  @update:value="emit('update-form-field', 'customTitle', $event)"
                />
              </AppFormItem>
              <AppFormItem label="摘录 / 摘要（可选）" class="span-2">
                <AppTextarea
                  :value="form.sourceExcerptManual"
                  :rows="5"
                  placeholder="粘贴核心段落、摘要或你关心的片段。"
                  @update:value="emit('update-form-field', 'sourceExcerptManual', $event)"
                />
              </AppFormItem>
            </div>
          </div>

          <div v-else class="step-panel">
            <AppFormItem label="上传文件">
              <AppUploadDragger
                :file-list="fileList"
                :multiple="false"
                :before-upload="beforeUpload"
                @remove="clearFiles"
              >
                <p class="upload-drag-icon">上传资料、纪要或提纲</p>
                <p class="upload-drag-text">把文件拖到这里，或者点击上传</p>
                <p class="upload-drag-hint">上传后会作为这次文章生成的主要素材。</p>
              </AppUploadDragger>
            </AppFormItem>
            <AppFormItem label="标题（可选）">
              <AppInput
                :value="form.customTitle"
                size="large"
                placeholder="如果你想指定最后成文标题，可以在这里填写"
                @update:value="emit('update-form-field', 'customTitle', $event)"
              />
            </AppFormItem>
          </div>

          <div class="article-compose-settings">
            <div class="form-grid-ant article-template-row">
              <AppFormItem label="模板类型">
                <AppSelect
                  :value="selectedTemplateCategory"
                  size="large"
                  :options="templateCategoryOptions"
                  @change="emit('template-category-change', $event)"
                />
              </AppFormItem>
              <AppFormItem label="公众号模板">
                <AppSelect
                  :value="templateValue"
                  size="large"
                  :options="templateSelectOptions"
                  @change="emit('template-change', $event)"
                />
              </AppFormItem>
            </div>

            <div class="article-single-row">
              <AppFormItem label="目标字数">
                <AppSelect
                  :value="form.wordCountRange"
                  size="large"
                  :options="wordCountOptions"
                  @update:value="emit('update-form-field', 'wordCountRange', $event)"
                />
              </AppFormItem>
            </div>

            <div class="article-single-row">
              <AppFormItem label="AI 味检测">
                <div class="article-detect-switch">
                  <AppSwitch
                    :checked="form.runQualityCheck"
                    checked-children="开启"
                    un-checked-children="关闭"
                    @update:checked="emit('update-form-field', 'runQualityCheck', $event)"
                  />
                  <span>开启后自动降 AI 并生成检测结果</span>
                </div>
              </AppFormItem>
            </div>

            <div class="article-single-row">
              <AppFormItem label="关注提示">
                <div class="article-inline-control">
                  <AppSwitch
                    :checked="form.followEnabled"
                    checked-children="开启"
                    un-checked-children="关闭"
                    @update:checked="emit('update-form-field', 'followEnabled', $event)"
                  />
                  <span>{{ form.followEnabled ? "文末追加关注提示" : "不自动追加关注提示" }}</span>
                </div>
              </AppFormItem>
            </div>

            <div class="article-single-row">
              <AppFormItem label="关注提示文案">
                <AppTextarea
                  :value="form.followText"
                  :rows="3"
                  placeholder="可不填，不填则使用当前账号默认文案"
                  @update:value="emit('update-form-field', 'followText', $event)"
                />
              </AppFormItem>
            </div>

            <div class="article-single-row">
              <AppFormItem label="风险提示">
                <AppSelect
                  :value="form.riskMode"
                  size="large"
                  :options="tailRiskModeOptions"
                  @update:value="emit('update-form-field', 'riskMode', $event)"
                />
              </AppFormItem>
            </div>

            <div class="article-single-row">
              <AppFormItem label="风险提示文案">
                <AppTextarea
                  :value="form.riskText"
                  :rows="3"
                  placeholder="可不填，不填则使用当前账号默认文案"
                  @update:value="emit('update-form-field', 'riskText', $event)"
                />
              </AppFormItem>
            </div>
          </div>
        </AppForm>
      </AppCard>

      <AppCard class="page-panel submit-card-vue" :bordered="false">
        <AppButton type="primary" size="large" :loading="submitting" @click="emit('submit')"> 开始生成 </AppButton>
      </AppCard>
    </main>
  </div>
</template>

<style scoped src="../styles/ArticleComposerPanel.css"></style>
