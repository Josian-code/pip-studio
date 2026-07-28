<script setup lang="ts">
import { AppCard, AppEmpty, AppSpin } from "@/shared/ui";
import type { StickerImage, StickerPlan } from "../types";

interface StickerEditorPlanPanelProps {
  plan: StickerPlan;
  planning?: boolean | undefined;
  selectedImageId?: string | undefined;
}

withDefaults(defineProps<StickerEditorPlanPanelProps>(), {
  planning: false,
  selectedImageId: "",
});

const emit = defineEmits<{
  "select-image": [image: StickerImage];
}>();
</script>

<template>
  <section class="sticker-plan-panel">
    <AppCard class="page-panel" :bordered="false" title="内容规划">
      <div v-if="planning" class="sticker-planning-state">
        <AppSpin />
        <span>正在生成内容规划、图片顺序和生图提示词</span>
      </div>
      <div class="sticker-plan-brief">
        <div>
          <label>贴图主题</label>
          <p>{{ plan.communicationGoal || "围绕这次素材，把重点拆成一组能快速看懂的信息图片。" }}</p>
        </div>
        <div>
          <label>读者收获</label>
          <p>{{ plan.readerTakeaway || "读者看完能理解核心信息，并知道为什么值得收藏或转发。" }}</p>
        </div>
      </div>

      <h3 class="sticker-flow-title">每张图的设计思路</h3>
      <div v-if="plan.images.length" class="sticker-flow-list">
        <button
          v-for="item in plan.images"
          :key="item.id"
          type="button"
          class="sticker-flow-item"
          :class="{ active: selectedImageId === item.id }"
          @click="emit('select-image', item)"
        >
          <strong>{{ item.order }}</strong>
          <span class="sticker-flow-copy">
            <b>{{ item.role || item.title }}</b>
            <em>{{ item.contentGoal || item.title }}</em>
            <small v-if="item.imageCopy">图中文字：{{ item.imageCopy }}</small>
            <small v-if="item.layout">版式：{{ item.layout }}</small>
            <small v-if="item.notes">设计理由：{{ item.notes }}</small>
          </span>
        </button>
      </div>
      <AppEmpty v-else class="sticker-inline-empty" description="规划生成后会显示每张图的设计思路" />
    </AppCard>
  </section>
</template>

<style scoped src="../styles/StickerEditorPlanPanel.css"></style>
