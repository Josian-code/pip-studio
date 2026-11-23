<script setup lang="ts">
import WriterPlanSidebar from "./WriterPlanSidebar.vue";
import WriterResultPanel from "./WriterResultPanel.vue";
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

interface WriterPlanPanelProps {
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
  imageTitleResolver: ImageTitleResolver;
}

withDefaults(defineProps<WriterPlanPanelProps>(), {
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
});

const emit = defineEmits<{
  "edit-image": [image: ContentPlanImageItem];
  "scroll-component": [component: ContentPlanComponentItem];
  "scroll-image": [image: ContentPlanImageItem];
  "scroll-section": [section: ContentPlanSection, index: number];
}>();
</script>

<template>
  <WriterResultPanel :title="plan || planningActive ? '创作思路' : '文章大纲'" variant="plan">
    <WriterPlanSidebar
      :plan="plan"
      :highlights="highlights"
      :component-plan="componentPlan"
      :component-items="componentItems"
      :visual-plan="visualPlan"
      :image-items="imageItems"
      :sections="sections"
      :writing-tips="writingTips"
      :manual-outline-items="manualOutlineItems"
      :stream-active="streamActive"
      :planning-active="planningActive"
      :image-regenerate-loading="imageRegenerateLoading"
      :image-regenerate-target="imageRegenerateTarget"
      :image-title-resolver="imageTitleResolver"
      @scroll-component="emit('scroll-component', $event)"
      @scroll-image="emit('scroll-image', $event)"
      @edit-image="emit('edit-image', $event)"
      @scroll-section="(section, index) => emit('scroll-section', section, index)"
    />
  </WriterResultPanel>
</template>
