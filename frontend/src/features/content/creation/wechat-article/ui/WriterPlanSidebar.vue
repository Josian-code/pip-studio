<script setup lang="ts">
import { Redo2 } from "lucide-vue-next";

import {
  contentPlanComponentLabel,
  contentPlanComponentPositionLabel,
  contentPlanImagePositionLabel,
  contentPlanLeadText,
  contentPlanSectionHeading,
  contentPlanSectionNumber,
} from "../lib/contentPlan";
import { AppSpin, AppTag } from "@/shared/ui";
import type {
  ContentPlan,
  ContentPlanComponentItem,
  ContentPlanHighlight,
  ContentPlanImageItem,
  ContentPlanPanelState,
  ContentPlanSection,
  ImageTitleResolver,
  WritingTipItem,
} from "../types/articleWriterViewTypes";

interface WriterPlanSidebarProps {
  plan?: ContentPlan | null | undefined;
  highlights?: ContentPlanHighlight[] | undefined;
  componentPlan?: ContentPlanPanelState | null | undefined;
  componentItems?: ContentPlanComponentItem[] | undefined;
  visualPlan?: ContentPlanPanelState | null | undefined;
  imageItems?: ContentPlanImageItem[] | undefined;
  sections?: ContentPlanSection[] | undefined;
  writingTips?: WritingTipItem[] | undefined;
  manualOutlineItems?: WritingTipItem[] | undefined;
  streamActive?: boolean | undefined;
  planningActive?: boolean | undefined;
  imageRegenerateLoading?: boolean | undefined;
  imageRegenerateTarget?: ContentPlanImageItem | null | undefined;
  imageTitleResolver?: ImageTitleResolver | undefined;
}

const props = withDefaults(defineProps<WriterPlanSidebarProps>(), {
  plan: null,
  highlights: () => [],
  componentPlan: null,
  componentItems: () => [],
  visualPlan: null,
  imageItems: () => [],
  sections: () => [],
  writingTips: () => [],
  manualOutlineItems: () => [],
  streamActive: false,
  planningActive: false,
  imageRegenerateLoading: false,
  imageRegenerateTarget: null,
  imageTitleResolver: (image?: ContentPlanImageItem | null) => image?.title || image?.caption || "正文插图",
});

const emit = defineEmits<{
  "edit-image": [image: ContentPlanImageItem];
  "scroll-component": [component: ContentPlanComponentItem];
  "scroll-image": [image: ContentPlanImageItem];
  "scroll-section": [section: ContentPlanSection, index: number];
}>();

function imageTitle(image: ContentPlanImageItem) {
  return props.imageTitleResolver?.(image) || "正文插图";
}

function componentTitle(component: ContentPlanComponentItem) {
  return component?.title || component?.sectionHeading || contentPlanComponentLabel(component?.componentType);
}
</script>

<template>
  <aside class="writer-plan-sidebar">
    <div v-if="plan" class="writer-plan-sidebar-head">
      <strong>文章大纲</strong>
      <span>按这次写作规划查看章节、插图和内容重点。</span>
    </div>

    <div v-if="planningActive" class="writer-planning-state">
      <AppSpin />
      <span>正在生成文章规划、章节结构和内容重点</span>
    </div>

    <div v-if="manualOutlineItems.length" class="writer-plan-block writer-plan-section-block">
      <div class="writer-plan-section-title"><span>正文结构</span><AppTag>{{ manualOutlineItems.length }} 项</AppTag></div>
      <ol class="writer-plan-section-list" aria-label="当前文章目录">
        <li v-for="(item, index) in manualOutlineItems" :key="index">
          <button type="button" class="writer-plan-section outline-entry" :disabled="item.sourceIndex == null"
            @click="emit('scroll-section', { sourceIndex: item.sourceIndex }, index)">
            <span class="writer-plan-section-head"><span>{{ contentPlanSectionNumber(index) }}</span><strong>{{ item.title }}</strong><AppTag>{{ item.label }}</AppTag></span>
          </button>
        </li>
      </ol>
    </div>
    <div v-if="plan" class="writer-plan-panel">
      <div v-if="plan.webSearch" class="writer-plan-block">
        <strong>参考资料</strong>
        <p v-if="!plan.webSearch.completed">当前模型不支持联网搜索，本次使用已有资料。</p>
        <p v-else-if="!plan.webSearch.sources.length">已完成联网搜索，未返回可引用的来源。</p>
        <p v-for="source in plan.webSearch.sources" :key="source.url">
          <a :href="source.url" target="_blank" rel="noopener noreferrer">{{ source.title || source.url }}</a>
        </p>
      </div>
      <div v-if="highlights.length" class="writer-plan-highlight-list">
        <div v-for="item in highlights" :key="item.label" class="writer-plan-highlight">
          <span>{{ item.label }}</span>
          <strong>{{ item.value }}</strong>
        </div>
      </div>

      <div v-if="sections.length" class="writer-plan-block writer-plan-section-block">
        <div class="writer-plan-section-title">
          <span>正文段落</span>
          <AppTag>规划 {{ sections.length }} 节</AppTag>
        </div>
        <div class="writer-plan-section-list">
          <div
            class="writer-plan-section writer-plan-section-lead"
            role="button"
            tabindex="0"
            title="点击定位到预览区开头"
            @click="emit('scroll-section', { sectionRole: 'lead' }, -1)"
            @keydown.enter.prevent="emit('scroll-section', { sectionRole: 'lead' }, -1)"
            @keydown.space.prevent="emit('scroll-section', { sectionRole: 'lead' }, -1)"
          >
            <div class="writer-plan-section-head">
              <span>开头</span>
              <strong>开篇导语</strong>
              <AppTag>正文</AppTag>
            </div>
            <p v-if="contentPlanLeadText(plan)">{{ contentPlanLeadText(plan) }}</p>
          </div>
          <div
            v-for="(section, index) in sections"
            :key="contentPlanSectionHeading(section, index) + '-' + index"
            class="writer-plan-section"
            role="button"
            tabindex="0"
            title="点击定位到预览区对应段落"
            @click="emit('scroll-section', section, index)"
            @keydown.enter.prevent="emit('scroll-section', section, index)"
            @keydown.space.prevent="emit('scroll-section', section, index)"
          >
            <div class="writer-plan-section-head">
              <span>{{ contentPlanSectionNumber(index) }}</span>
              <strong>{{ contentPlanSectionHeading(section, index) }}</strong>
              <AppTag>正文</AppTag>
            </div>
            <p v-if="section.goal">{{ section.goal }}</p>
            <small v-if="section.evidenceAnchor">{{ section.evidenceAnchor }}</small>
          </div>
        </div>
      </div>

      <div v-if="componentPlan" class="writer-plan-block writer-plan-component-block">
        <div class="writer-plan-component-head">
          <span>结构组件</span>
          <AppTag>
            {{ componentPlan.enabled ? `规划 ${componentPlan.count || componentItems.length || 1} 个` : "不使用" }}
          </AppTag>
        </div>
        <p v-if="componentPlan.decisionReason">{{ componentPlan.decisionReason }}</p>
        <p v-else-if="componentPlan.skipReason">{{ componentPlan.skipReason }}</p>
        <div v-if="componentItems.length" class="writer-plan-component-list">
          <div
            v-for="component in componentItems"
            :key="component.componentId"
            class="writer-plan-component-item"
            role="button"
            tabindex="0"
            title="点击定位到预览区对应结构组件"
            @click="emit('scroll-component', component)"
            @keydown.enter.prevent="emit('scroll-component', component)"
            @keydown.space.prevent="emit('scroll-component', component)"
          >
            <div class="writer-plan-component-item-head">
              <strong>{{ componentTitle(component) }}</strong>
              <AppTag>{{ contentPlanComponentLabel(component.componentType) }}</AppTag>
            </div>
            <div class="writer-plan-component-detail">
              <p>位置：{{ contentPlanComponentPositionLabel(component) }}</p>
              <p v-if="component.contentGoal">{{ component.contentGoal }}</p>
              <p v-else-if="component.componentMatchReason">{{ component.componentMatchReason }}</p>
            </div>
          </div>
        </div>
      </div>

      <div v-if="visualPlan" class="writer-plan-block writer-plan-image-block">
        <div class="writer-plan-image-head">
          <span>正文插图</span>
          <AppTag>
            {{ visualPlan.enabled ? `规划 ${visualPlan.count || imageItems.length || 1} 张` : "不加图" }}
          </AppTag>
        </div>
        <p v-if="visualPlan.decisionReason">{{ visualPlan.decisionReason }}</p>
        <p v-else-if="visualPlan.skipReason">{{ visualPlan.skipReason }}</p>
        <div v-if="imageItems.length" class="writer-plan-image-list">
          <div
            v-for="image in imageItems"
            :key="image.imageId"
            class="writer-plan-image-item"
            role="button"
            tabindex="0"
            title="点击定位到预览区对应插图"
            @click="emit('scroll-image', image)"
            @keydown.enter.prevent="emit('scroll-image', image)"
            @keydown.space.prevent="emit('scroll-image', image)"
          >
            <div class="writer-plan-image-item-head">
              <strong>{{ imageTitle(image) }}</strong>
              <button
                type="button"
                class="writer-plan-image-regenerate"
                :disabled="streamActive || imageRegenerateLoading"
                :title="
                  imageRegenerateLoading && imageRegenerateTarget?.imageId === image.imageId
                    ? '正在重新生成'
                    : '重新生成正文插图'
                "
                aria-label="重新生成正文插图"
                @click.stop="emit('edit-image', image)"
              >
                <span
                  v-if="imageRegenerateLoading && imageRegenerateTarget?.imageId === image.imageId"
                  class="writer-plan-image-spinner"
                  aria-hidden="true"
                ></span>
                <Redo2 v-else />
              </button>
            </div>
            <div class="writer-plan-image-detail">
              <p>位置：{{ contentPlanImagePositionLabel(image) }}</p>
              <p v-if="image.prompt" :title="image.prompt">提示词：{{ image.prompt }}</p>
            </div>
          </div>
        </div>
      </div>
    </div>
    <p v-else-if="!planningActive && !manualOutlineItems.length" class="writer-plan-empty">开始写作后，这里会显示文章目录。</p>
  </aside>
</template>

<style scoped src="../styles/WriterPlanSidebar.css"></style>
