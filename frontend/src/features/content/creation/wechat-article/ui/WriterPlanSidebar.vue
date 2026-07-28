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
    <div class="writer-plan-sidebar-head">
      <strong>文章大纲</strong>
      <span>按这次写作规划查看章节、插图和内容重点。</span>
    </div>

    <div v-if="planningActive" class="writer-planning-state">
      <AppSpin />
      <span>正在生成文章规划、章节结构和内容重点</span>
    </div>

    <div v-if="plan" class="writer-plan-panel">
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
    <div v-else class="writer-plan-empty">
      <div class="writer-plan-manual-intro">
        <span>公众号写作小技巧</span>
        <strong>自由写作时先把阅读路径搭清楚</strong>
        <p>全新创作不生成 AI 大纲，这里放写公众号时常用的检查点。右侧组件库负责搭版式，中间预览区直接写正文。</p>
      </div>
      <div class="writer-plan-manual-list">
        <div
          v-for="item in writingTips"
          :key="`${item.label}-${item.title}`"
          class="writer-plan-section writer-plan-section-manual"
        >
          <div class="writer-plan-section-head">
            <span>{{ item.label }}</span>
            <strong>{{ item.title }}</strong>
          </div>
          <p>{{ item.desc }}</p>
        </div>
      </div>
      <div v-if="manualOutlineItems.length" class="writer-plan-manual-outline">
        <div class="writer-plan-manual-outline-head">
          <strong>当前手写结构</strong>
          <span>来自正文标题</span>
        </div>
        <div class="writer-plan-manual-list">
          <div
            v-for="item in manualOutlineItems"
            :key="`outline-${item.label}-${item.title}`"
            class="writer-plan-section writer-plan-section-manual"
          >
            <div class="writer-plan-section-head">
              <span>{{ item.label }}</span>
              <strong>{{ item.title }}</strong>
            </div>
            <p>{{ item.desc }}</p>
          </div>
        </div>
      </div>
    </div>
  </aside>
</template>

<style scoped src="../styles/WriterPlanSidebar.css"></style>
