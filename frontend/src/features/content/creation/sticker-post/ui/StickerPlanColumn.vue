<script setup lang="ts">
import { AppButton, AppCard } from "@/shared/ui";
import type { StickerImage, StickerPlan } from "../types";

interface StickerPlanColumnProps {
  plan: StickerPlan;
  selectedImageId?: string | undefined;
  generatingAll?: boolean | undefined;
}

withDefaults(defineProps<StickerPlanColumnProps>(), {
  selectedImageId: "",
  generatingAll: false,
});

const emit = defineEmits<{
  "select-image": [imageId: string];
  "generate-image": [image: StickerImage];
  "generate-all": [];
}>();
</script>

<template>
  <section v-if="plan.sourceType !== 'upload'" class="sticker-plan-column">
    <AppCard class="page-panel" :bordered="false" title="规划思路">
      <div class="sticker-thinking-list">
        <span v-for="item in plan.thinking" :key="item">{{ item }}</span>
      </div>
    </AppCard>

    <AppCard class="page-panel" :bordered="false" title="图片规划">
      <div class="sticker-image-plan-list">
        <article
          v-for="item in plan.images"
          :key="item.id"
          class="sticker-image-plan"
          :class="{ active: selectedImageId === item.id }"
          @click="emit('select-image', item.id)"
        >
          <div class="sticker-image-order">{{ item.order }}</div>
          <div>
            <strong>{{ item.role }}</strong>
            <span>{{ item.title }}</span>
          </div>
          <AppButton size="small" :loading="item.generating" @click.stop="emit('generate-image', item)">
            {{ item.url ? "重生成" : "生成" }}
          </AppButton>
        </article>
      </div>
      <AppButton block :loading="generatingAll" @click="emit('generate-all')">生成全部图片</AppButton>
    </AppCard>
  </section>
</template>

<style scoped src="../styles/StickerPlanColumn.css"></style>
