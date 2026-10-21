<script setup lang="ts">
import type { AccountCanvas } from '../api/account-content-defaults.types';

import { computed } from 'vue';
import { InputNumber, Select } from 'ant-design-vue';

const props = defineProps<{ value?: AccountCanvas | null; disabled?: boolean; inheritLabel?: string }>();
const emit = defineEmits<{ 'update:value': [value: AccountCanvas | undefined] }>();
const modes = computed(() => [
  { value: '', label: props.inheritLabel || '使用初始值（16:9）' },
  { value: 'ratio', label: '宽高比例' },
  { value: 'pixels', label: '明确像素' },
]);
function changeMode(mode: unknown) {
  emit('update:value', mode === 'ratio'
    ? { mode: 'ratio', ratioWidth: 16, ratioHeight: 9 }
    : mode === 'pixels' ? { mode: 'pixels', widthPx: 1920, heightPx: 1080 } : undefined);
}
function changeSide(side: 'width' | 'height', value: null | number | string) {
  const canvas = props.value;
  if (!canvas) return;
  const key = canvas.mode === 'ratio'
    ? side === 'width' ? 'ratioWidth' : 'ratioHeight'
    : side === 'width' ? 'widthPx' : 'heightPx';
  emit('update:value', { ...canvas, [key]: typeof value === 'number' ? value : undefined });
}
</script>

<template>
  <div class="grid content-start gap-3">
    <label class="grid gap-1 text-sm">
      画布规格
      <Select :value="value?.mode || ''" :disabled="disabled" :options="modes" @change="changeMode" />
    </label>
    <div v-if="value" class="grid grid-cols-2 gap-3">
      <label class="grid gap-1 text-sm">
        {{ value.mode === 'ratio' ? '宽比例' : '宽度（像素）' }}
        <InputNumber class="w-full" :value="(value.mode === 'ratio' ? value.ratioWidth : value.widthPx) ?? undefined"
          :disabled="disabled" :min="1" :max="16384" :precision="0" @change="changeSide('width', $event)" />
      </label>
      <label class="grid gap-1 text-sm">
        {{ value.mode === 'ratio' ? '高比例' : '高度（像素）' }}
        <InputNumber class="w-full" :value="(value.mode === 'ratio' ? value.ratioHeight : value.heightPx) ?? undefined"
          :disabled="disabled" :min="1" :max="16384" :precision="0" @change="changeSide('height', $event)" />
      </label>
    </div>
  </div>
</template>
