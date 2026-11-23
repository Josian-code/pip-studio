<script setup lang="ts">
import type {
  AccountCanvas,
  AccountContentDefaults,
} from '../api/account-content-defaults.types';
import { Button, Input, InputNumber, Select, Tooltip } from 'ant-design-vue';
import { RotateCcw } from 'lucide-vue-next';
import { ACCOUNT_DEFAULT_FIELDS } from '../config/account-preferences.constant';
import AccountCanvasEditor from './AccountCanvasEditor.vue';

const props = defineProps<{
  type: keyof AccountContentDefaults;
  value: AccountContentDefaults;
  inherited: AccountContentDefaults;
  disabled?: boolean;
}>();
const emit = defineEmits<{ 'update:value': [value: AccountContentDefaults] }>();
function own(key: string) {
  return (props.value[props.type] as Record<string, unknown> | undefined)?.[
    key
  ];
}
function effective(key: string) {
  return (
    own(key) ??
    (props.inherited[props.type] as Record<string, unknown> | undefined)?.[key]
  );
}
function update(key: string, value: unknown) {
  const fields: Record<string, unknown> = { ...props.value[props.type] };
  if (value === undefined || value === null || value === '') delete fields[key];
  else fields[key] = value;
  const next = { ...props.value };
  if (Object.keys(fields).length) next[props.type] = fields;
  else delete next[props.type];
  emit('update:value', next);
}
function canvasLabel() {
  const canvas = (
    props.inherited[props.type] as { canvas?: AccountCanvas } | undefined
  )?.canvas;
  return canvas?.mode === 'pixels'
    ? `${canvas.widthPx} × ${canvas.heightPx} 像素`
    : canvas
      ? `${canvas.ratioWidth}:${canvas.ratioHeight}`
      : '由本次创作决定';
}
</script>
<template>
  <div class="grid items-start gap-4 sm:grid-cols-2 lg:grid-cols-3">
    <AccountCanvasEditor
      v-if="type === 'image' || type === 'video'"
      :value="own('canvas') as AccountCanvas | undefined"
      :disabled="disabled"
      :inherit-label="`使用默认（${canvasLabel()}）`"
      @update:value="update('canvas', $event)"
    />
    <div
      v-for="field in ACCOUNT_DEFAULT_FIELDS[type].filter((item) => type !== 'article' || item.key !== 'imageCount')"
      :key="field.key"
      class="grid content-start gap-1"
    >
      <div class="flex h-5 items-center justify-between gap-2">
        <label :for="`account-${type}-${field.key}`" class="text-sm">{{
          field.label
        }}</label>
        <Tooltip v-if="own(field.key) != null" title="恢复默认">
          <Button
            class="!h-5 !w-5 !p-0"
            type="text"
            size="small"
            :disabled="disabled"
            :aria-label="`${field.label}恢复默认`"
            @click="update(field.key, undefined)"
          >
            <template #icon><RotateCcw :size="12" /></template>
          </Button>
        </Tooltip>
        <span v-else class="text-xs text-muted-foreground">默认</span>
      </div>
      <InputNumber
        v-if="field.kind === 'number'"
        :id="`account-${type}-${field.key}`"
        class="w-full"
        :value="effective(field.key) as number | undefined"
        :min="field.min"
        :max="field.max"
        :precision="field.precision"
        :disabled="disabled"
        @change="update(field.key, $event)"
      />
      <Input
        v-else-if="field.kind === 'text'"
        :id="`account-${type}-${field.key}`"
        :value="effective(field.key) as string | undefined"
        :maxlength="field.max"
        :disabled="disabled"
        @update:value="update(field.key, $event)"
      />
      <Select
        v-else
        :id="`account-${type}-${field.key}`"
        :value="effective(field.key) ? 'yes' : 'no'"
        :disabled="disabled"
        :options="[
          { value: 'yes', label: '是' },
          { value: 'no', label: '否' },
        ]"
        @change="update(field.key, $event === 'yes')"
      />
      <Button v-if="type === 'article' && field.key !== 'targetWords'" type="link" size="small" :disabled="disabled" @click="update(field.key, 0)">{{ field.key === 'paragraphCount' ? '按内容安排' : '不预设配图' }}</Button>
    </div>
  </div>
</template>
<style scoped>
:deep(.ant-input-number) {
  width: 100%;
}
</style>
