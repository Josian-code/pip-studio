<script setup lang="ts">
import { AppFormItem, AppInput, AppInputPassword, AppSelect } from "@/shared/ui";
import type { AccountConnectionParameterField } from "../api";
import AccountFieldLabel from "./AccountFieldLabel.vue";

const props = defineProps<{
  fields: AccountConnectionParameterField[];
  values: Record<string, string>;
  secrets: Record<string, string>;
  configured?: Record<string, boolean>;
  disabled?: boolean;
  ordinaryReadonly?: boolean;
}>();
const emit = defineEmits<{
  "update:values": [value: Record<string, string>];
  "update:secrets": [value: Record<string, string>];
}>();
function update(field: AccountConnectionParameterField, value: unknown) {
  const next = { ...(field.secret ? props.secrets : props.values), [field.key]: String(value ?? "") };
  if (field.secret) emit("update:secrets", next);
  else emit("update:values", next);
}
</script>

<template>
  <div class="grid grid-cols-1 items-start gap-x-6 gap-y-4 md:grid-cols-2">
    <AppFormItem v-for="field in fields.filter((item) => item.valueOwner !== 'systemApplication')" :key="field.key">
      <template #label><AccountFieldLabel :label="field.label" :required="field.required" /></template>
      <AppInputPassword v-if="field.secret" :value="secrets[field.key]" :maxlength="field.maxLength" :disabled="disabled" autocomplete="new-password"
        :placeholder="configured?.[field.key] ? '已配置，留空保留' : field.placeholder || `填写${field.label}`" :aria-label="field.label" @update:value="update(field, $event)" />
      <AppSelect v-else-if="field.inputType === 'select'" :value="values[field.key]" :options="field.options"
        :disabled="disabled || ordinaryReadonly" :aria-label="field.label" @update:value="update(field, $event)" />
      <AppInput v-else :value="values[field.key]" :maxlength="field.maxLength" :disabled="disabled || ordinaryReadonly"
        :aria-label="field.label" :placeholder="field.placeholder || `填写${field.label}`" autocomplete="off" @update:value="update(field, $event)" />
    </AppFormItem>
  </div>
</template>
