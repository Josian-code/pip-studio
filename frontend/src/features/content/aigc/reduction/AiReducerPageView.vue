<script setup lang="ts">
import { AppAlert, AppButton, AppCard, AppCol, AppEmpty, AppRow, AppSegmented, AppTag } from "@/shared/ui";
import type { ReducibleDraftItem } from "./api";
import type { AiReducerState } from "./model/runtime/useAiReducerRuntime";

interface AiTasteModeOption {
  label: string;
  value: string;
}

const props = defineProps<{
  aiTasteModeOptions: AiTasteModeOption[];
  drafts: ReducibleDraftItem[];
  isReducing: boolean;
  state: AiReducerState;
}>();

const emit = defineEmits<{
  (event: "load"): void;
  (event: "open-draft", articleId: string | number): void;
  (event: "reduce-draft-ai", articleId: string | number): void;
  (event: "update-ai-taste-mode", value: string): void;
}>();

function isDraftId(value: ReducibleDraftItem["id"]): value is string | number {
  return typeof value === "string" || typeof value === "number";
}

function openDraft(item: ReducibleDraftItem) {
  if (isDraftId(item.id)) {
    emit("open-draft", item.id);
  }
}

function reduceDraftAi(item: ReducibleDraftItem) {
  if (isDraftId(item.id)) {
    emit("reduce-draft-ai", item.id);
  }
}

function isRefreshingQuality(item: ReducibleDraftItem): boolean {
  return isDraftId(item.id) ? Boolean(props.state.refreshingQualityIds[item.id]) : false;
}
</script>

<template>
  <div class="list-page-vue ai-reducer-page" :aria-busy="state.loading">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" />

    <div class="page-toolbar-row page-toolbar-row-right">
      <div class="ai-reducer-hero-actions">
        <AppSegmented
          :value="state.aiTasteMode"
          :options="aiTasteModeOptions"
          @update:value="emit('update-ai-taste-mode', String($event))"
        />
        <AppButton @click="emit('load')">刷新草稿</AppButton>
      </div>
    </div>

    <AppRow :gutter="[20, 20]">
      <AppCol :xs="24" :xl="8">
        <AppCard class="page-panel metric-panel-vue" :bordered="false">
          <strong>{{ drafts.length }}</strong>
          <span>可修订草稿</span>
        </AppCard>
      </AppCol>
      <AppCol :xs="24" :xl="8">
        <AppCard class="page-panel metric-panel-vue" :bordered="false">
          <strong>{{ state.payload?.draftQuota?.used || 0 }}</strong>
          <span>草稿数量</span>
        </AppCard>
      </AppCol>
      <AppCol :xs="24" :xl="8">
        <AppCard class="page-panel metric-panel-vue" :bordered="false">
          <strong>{{ state.finishedId ? "已完成" : "待选择" }}</strong>
          <span>最近一次修订</span>
        </AppCard>
      </AppCol>
    </AppRow>

    <AppAlert
      v-if="state.lastMessage"
      class="ai-reducer-result"
      type="success"
      show-icon
      :message="state.lastMessage"
    />

    <AppCard class="page-panel" :bordered="false" title="选择草稿">
      <div v-if="drafts.length" class="rich-list-vue">
        <article v-for="item in drafts" :key="item.id" class="rich-row-vue">
          <button type="button" class="rich-row-main is-button" @click="openDraft(item)">
            <strong>{{ item.title }}</strong>
            <span>{{ item.summary || "这篇文章还没有补充摘要说明。" }}</span>
            <div class="rich-row-meta">
              <AppTag color="green">{{ item.sourceTypeLabel || "手动草稿" }}</AppTag>
              <AppTag>{{ item.statusLabel || item.status }}</AppTag>
              <AppTag v-if="item.qualityLabel" color="blue">{{ item.qualityLabel }}</AppTag>
              <AppTag
                v-for="label in (item.qualityHumanizerLabels || []).slice(0, 2)"
                :key="`${item.id}-${label}`"
                color="orange"
                >{{ label }}</AppTag
              >
              <AppTag v-if="state.finishedId === item.id" color="success">刚刚修订</AppTag>
              <AppTag v-if="isRefreshingQuality(item)" color="gold">评分刷新中</AppTag>
              <span>{{ item.updatedAt }}</span>
            </div>
            <span v-if="item.qualityHumanizerSummary">{{ item.qualityHumanizerSummary }}</span>
          </button>
          <div class="rich-row-actions">
            <AppButton
              type="primary"
              :loading="state.reducingId === item.id"
              :disabled="isReducing && state.reducingId !== item.id"
              @click="reduceDraftAi(item)"
            >
              降低 AI 味道
            </AppButton>
            <AppButton ghost @click="openDraft(item)">打开编辑</AppButton>
          </div>
        </article>
      </div>
      <AppEmpty v-else-if="!state.loading" description="当前还没有可修订草稿" />
    </AppCard>
  </div>
</template>

<style scoped src="./AiReducerPageView.css"></style>
