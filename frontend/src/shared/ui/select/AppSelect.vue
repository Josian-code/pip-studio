<script setup lang="ts">
import { computed, nextTick, ref, useAttrs, watch } from "vue";

import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/shared/ui/shadcn/select";
import { cn } from "@/shared/lib/cn";
import { withoutUndefinedProps } from "@/shared/lib/props";

defineOptions({ name: "AppSelect" });

type SelectValueType = unknown;

interface SelectOption {
  colors?: Record<string, string> | undefined;
  description?: string | undefined;
  disabled?: boolean | undefined;
  label?: string | undefined;
  summary?: string | undefined;
  value?: unknown | undefined;
}

const props = defineProps<{
  disabled?: boolean | undefined;
  loading?: boolean | undefined;
  options?: SelectOption[] | undefined;
  placeholder?: string | undefined;
  popupClassName?: string | undefined;
  size?: "small" | "middle" | "large" | undefined;
  value?: SelectValueType | undefined;
}>();

const emit = defineEmits<{
  "update:value": [value: unknown];
  change: [value: unknown];
}>();

const attrs = useAttrs();
const open = ref(false);
const EMPTY_SELECT_KEY = "__pip_studio_empty_select_value__";

const selectOptions = computed(() => props.options || []);
const enabled = computed(() => !props.disabled && !props.loading);
const selectedOption = computed(() => selectOptions.value.find((item) => sameValue(item.value, props.value)) || null);
const selectedKey = computed(() => (selectedOption.value ? valueKey(selectedOption.value.value) : undefined));
const displayLabel = computed(() => {
  const option = selectedOption.value;
  if (option) return optionLabel(option);
  return props.placeholder || "";
});

const triggerClass = computed(() =>
  cn(
    props.size === "small" && "h-8 rounded-studioXs px-3",
    props.size === "large" && "h-11 rounded-studioSm px-4",
    !selectedOption.value && "text-studio-faint",
    attrs.class as string
  )
);

const contentClass = computed(() => cn("z-[130]", props.popupClassName));
const rootProps = computed(() =>
  withoutUndefinedProps({
    disabled: !enabled.value,
    modelValue: selectedKey.value,
    open: open.value,
  })
);

function sameValue(left: unknown, right: unknown): boolean {
  return String(left ?? "") === String(right ?? "");
}

function valueKey(value: unknown): string {
  const raw = String(value ?? "");
  return raw ? raw : EMPTY_SELECT_KEY;
}

function optionLabel(option: SelectOption): string {
  return String(option.label || option.value || "");
}

async function openDropdown() {
  if (!enabled.value) return;
  open.value = true;
  await nextTick();
}

function close() {
  open.value = false;
}

function handleValueChange(nextKey: unknown) {
  const option = selectOptions.value.find((item) => valueKey(item.value) === valueKey(nextKey));
  if (!option || option.disabled) return;
  emit("update:value", option.value);
  emit("change", option.value);
}

watch(enabled, (value) => {
  if (!value) close();
});

defineExpose({
  close,
  openDropdown,
});
</script>

<template>
  <Select v-bind="rootProps" @update:open="open = $event" @update:model-value="handleValueChange">
    <SelectTrigger
      v-bind="{ ...$attrs, class: undefined }"
      :class="triggerClass"
      :aria-busy="loading ? 'true' : undefined"
    >
      <SelectValue :placeholder="placeholder || ''">
        {{ displayLabel }}
      </SelectValue>
    </SelectTrigger>

    <SelectContent position="popper" :class="contentClass">
      <SelectItem
        v-for="option in selectOptions"
        :key="valueKey(option.value)"
        :value="valueKey(option.value)"
        :disabled="Boolean(option.disabled)"
      >
        <slot name="option" :option="option" :label="optionLabel(option)" :value="option.value">
          {{ optionLabel(option) }}
        </slot>
      </SelectItem>
      <div v-if="!selectOptions.length" class="px-2 py-2 text-[14px] leading-5 text-studio-faint">暂无选项</div>
      <slot></slot>
    </SelectContent>
  </Select>
</template>
