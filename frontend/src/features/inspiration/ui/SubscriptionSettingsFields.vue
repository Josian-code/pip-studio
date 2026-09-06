<script setup lang="ts">
import { useId } from "vue";
import { AppInput } from "@/shared/ui";
import type { InspirationSubscriptionSettings } from "../api/types";

defineProps<{ categories?: string[] | undefined; suggestedName?: string | undefined }>();
const settings = defineModel<InspirationSubscriptionSettings>({ required: true });
const categoryId = useId();
</script>

<template>
  <div class="inspiration-subscription-settings">
    <label>
      <span>订阅名称</span>
      <AppInput
        :value="settings.customTitle || ''"
        :maxlength="255"
        :placeholder="suggestedName || '使用来源名称'"
        @update:value="settings = { ...settings, customTitle: String($event || '') }"
      />
    </label>
    <label>
      <span>目录</span>
      <AppInput
        :value="settings.category || ''"
        :list="categoryId"
        :maxlength="1024"
        placeholder="未分类"
        @update:value="settings = { ...settings, category: String($event || '') }"
      />
      <datalist :id="categoryId"><option v-for="category in categories" :key="category" :value="category" /></datalist>
    </label>
    <label class="inspiration-subscription-setting-toggle">
      <input
        type="checkbox"
        :checked="settings.isPrivate"
        @change="settings = { ...settings, isPrivate: ($event.target as HTMLInputElement).checked }"
      />
      <span>私密订阅</span>
    </label>
    <label class="inspiration-subscription-setting-toggle">
      <input
        type="checkbox"
        :checked="settings.hideFromTimeline"
        @change="settings = { ...settings, hideFromTimeline: ($event.target as HTMLInputElement).checked }"
      />
      <span>从聚合时间线隐藏</span>
    </label>
  </div>
</template>

<style scoped>
.inspiration-subscription-settings {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  margin-block: 16px;
}
.inspiration-subscription-settings > label {
  display: grid;
  min-width: 0;
  gap: 8px;
  font-size: 13px;
}
.inspiration-subscription-settings > .inspiration-subscription-setting-toggle {
  display: flex;
  align-items: center;
}
@media (width <= 540px) {
  .inspiration-subscription-settings {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
