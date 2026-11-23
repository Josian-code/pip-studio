<script setup lang="ts">
import { AppFormItem, AppInputNumber, AppSelect } from "@/shared/ui";
import type { AccountCanvas } from "../api";

const props = defineProps<{ value?: AccountCanvas | undefined; inherited: boolean; disabled?: boolean; label?: string }>();
const emit = defineEmits<{ "update:value": [value: AccountCanvas | undefined] }>();
const modes = [{ value: "inherit", label: "使用平台默认" }, { value: "ratio", label: "宽高比例" }, { value: "pixels", label: "固定像素" }];
function changeMode(raw: unknown) {
  emit("update:value", props.value && props.value.mode === raw ? { ...props.value } : raw === "ratio" ? { mode: "ratio", ratioWidth: 16, ratioHeight: 9 }
    : raw === "pixels" ? { mode: "pixels", widthPx: 1920, heightPx: 1080 } : undefined);
}
function changeSide(side: "width" | "height", value: number | null) {
  const canvas = props.value;
  if (!canvas) return;
  const key = canvas.mode === "ratio" ? side === "width" ? "ratioWidth" : "ratioHeight" : side === "width" ? "widthPx" : "heightPx";
  const next = { ...canvas, [key]: value ?? undefined };
  emit("update:value", next);
}
</script>

<template>
  <div class="space-y-3">
    <AppFormItem :label="label || '默认画布'">
      <AppSelect :value="inherited ? 'inherit' : value?.mode" :options="modes" :disabled="disabled" :aria-label="label || '默认画布'" @update:value="changeMode" />
    </AppFormItem>
    <div v-if="value" class="grid grid-cols-2 gap-3">
      <AppFormItem :label="value.mode === 'ratio' ? '宽比例' : '宽度（像素）'">
        <AppInputNumber :value="value.mode === 'ratio' ? value.ratioWidth : value.widthPx" :min="1" :max="16384"
          :precision="0" :disabled="disabled" :aria-label="value.mode === 'ratio' ? '宽比例' : '宽度（像素）'" @update:value="changeSide('width', $event)" />
      </AppFormItem>
      <AppFormItem :label="value.mode === 'ratio' ? '高比例' : '高度（像素）'">
        <AppInputNumber :value="value.mode === 'ratio' ? value.ratioHeight : value.heightPx" :min="1" :max="16384"
          :precision="0" :disabled="disabled" :aria-label="value.mode === 'ratio' ? '高比例' : '高度（像素）'" @update:value="changeSide('height', $event)" />
      </AppFormItem>
    </div>
  </div>
</template>
