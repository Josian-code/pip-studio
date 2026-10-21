<script setup lang="ts">
import { platformPickerEntries } from "../config/platforms";
import type { PlatformEntry } from "../model/platform.types";
import PlatformLogo from "./PlatformLogo.vue";

defineOptions({ name: "PlatformGrid" });

const props = withDefaults(
  defineProps<{
    entries?: PlatformEntry[] | undefined;
    disabled?: boolean;
  }>(),
  {
    entries: () => platformPickerEntries,
    disabled: false,
  }
);

const emit = defineEmits<{
  select: [item: PlatformEntry];
}>();
</script>

<template>
  <div class="platform-grid-vue">
    <button
      v-for="item in props.entries"
      :key="item.key"
      type="button"
      class="platform-grid-vue-item"
      :class="{ enabled: item.mvpEnabled }"
      :disabled="props.disabled"
      @click="emit('select', item)"
    >
      <PlatformLogo :entry="item" />
      <strong>{{ item.label }}</strong>
    </button>
  </div>
</template>

<style scoped>
.platform-grid-vue {
  --platform-grid-cell-size: clamp(84px, 5.8vw, 112px);
  --platform-grid-column-gap: clamp(20px, 2.4vw, 38px);
  --platform-grid-row-gap: clamp(24px, 3vh, 36px);
  --platform-grid-logo-radius: clamp(16px, 1.1vw, 20px);
  --platform-grid-logo-size: clamp(60px, 3.8vw, 72px);

  display: grid;
  width: 100%;
  grid-auto-flow: dense;
  grid-template-columns: repeat(auto-fit, minmax(var(--platform-grid-cell-size), var(--platform-grid-cell-size)));
  gap: var(--platform-grid-row-gap) var(--platform-grid-column-gap);
  justify-content: center;
  place-items: start center;
}

.platform-grid-vue-item {
  position: relative;
  display: grid;
  width: var(--platform-grid-cell-size);
  min-width: 0;
  justify-items: center;
  gap: 12px;
  border: 0;
  background: transparent;
  color: #1d1d1f;
  cursor: pointer;
  padding: 0;
  text-align: center;
}

.platform-grid-vue-item.enabled :deep(.platform-logo-vue) {
  outline: none;
}

.platform-grid-vue-item :deep(.platform-logo-vue) {
  width: var(--platform-grid-logo-size);
  height: var(--platform-grid-logo-size);
  border-radius: var(--platform-grid-logo-radius);
}

.platform-grid-vue-item :deep(.platform-logo-vue.has-image) {
  border: 0;
  background: transparent;
  box-shadow: none;
  padding: 0;
}

.platform-grid-vue-item :deep(.platform-logo-vue.has-image img) {
  border-radius: inherit;
  background: transparent;
  clip-path: none;
  filter:
    drop-shadow(0 0 0.45px rgb(29 29 31 / 22%))
    drop-shadow(0 1px 1.5px rgb(29 29 31 / 8%));
  object-fit: contain;
}

.platform-grid-vue-item:hover :deep(.platform-logo-vue) {
  transform: translateY(-2px);
  box-shadow: 0 10px 24px rgb(29 29 31 / 14%);
}

.platform-grid-vue-item:hover :deep(.platform-logo-vue.has-image) {
  box-shadow: none;
}

.platform-grid-vue-item:hover :deep(.platform-logo-vue.has-image img) {
  filter:
    drop-shadow(0 0 0.5px rgb(29 29 31 / 28%))
    drop-shadow(0 1px 2px rgb(29 29 31 / 10%));
}

.platform-grid-vue-item:disabled {
  cursor: progress;
  opacity: 0.62;
}

.platform-grid-vue-item:disabled:hover :deep(.platform-logo-vue) {
  transform: none;
  box-shadow: none;
}

.platform-grid-vue-item strong {
  max-width: var(--platform-grid-cell-size);
  overflow: hidden;
  color: rgb(29 29 31 / 78%);
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (width <= 1200px) {
  .platform-grid-vue {
    --platform-grid-cell-size: clamp(80px, 8vw, 100px);
    --platform-grid-logo-size: clamp(56px, 6.2vw, 66px);
  }
}

@media (height <= 820px) and (width > 1200px) {
  .platform-grid-vue {
    --platform-grid-logo-size: clamp(56px, 3.2vw, 66px);
    --platform-grid-row-gap: 20px;
  }

  .platform-grid-vue-item {
    gap: 10px;
  }
}

@media (width <= 768px) {
  .platform-grid-vue {
    --platform-grid-cell-size: clamp(72px, 20vw, 88px);
    --platform-grid-column-gap: 18px;
    --platform-grid-row-gap: 28px;
    --platform-grid-logo-size: 56px;

    width: min(100%, 412px);
  }
}
</style>
