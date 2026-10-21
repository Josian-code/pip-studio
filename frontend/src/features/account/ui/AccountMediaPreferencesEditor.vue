<script setup lang="ts">
import { computed } from "vue";
import { AppAutoComplete, AppFormItem, AppInput, AppInputNumber, AppSelect, AppTextarea } from "@/shared/ui";
import AccountFieldLabel from "./AccountFieldLabel.vue";
import type { AccountMediaPreferences } from "../api/account-profile.api";
import {
  ACCOUNT_IMAGE_RATIO_OPTIONS,
  ACCOUNT_MEDIA_PREFERENCE_MODULES,
} from "../config/account-profile.constant";
import type { AccountMediaModuleKey, AccountMediaPreferenceField } from "../config/account-profile.constant";

const props = defineProps<{ value: AccountMediaPreferences; types: string[]; disabled?: boolean }>();
const emit = defineEmits<{ "update:value": [value: AccountMediaPreferences] }>();

const modules = computed(() => ACCOUNT_MEDIA_PREFERENCE_MODULES.filter((module) =>
  props.types.includes(module.key === "text" ? "article" : module.key) && module.key !== "code"));

function fieldValue(module: AccountMediaModuleKey, field: AccountMediaPreferenceField): string | number | null {
  const value = props.value[module];
  if (!value || !(field.key in value)) return field.input === "count" ? null : "";
  const current: unknown = Reflect.get(value, field.key);
  if (Array.isArray(current)) return current.join("\n");
  return typeof current === "string" || typeof current === "number" ? current : null;
}

function updateField(module: AccountMediaModuleKey, field: AccountMediaPreferenceField, raw: unknown) {
  const value = field.input === "lines"
    ? String(raw || "").split(/\r?\n/).map((item) => item.trim()).filter(Boolean)
    : field.input === "count" ? (typeof raw === "number" ? raw : null) : String(raw ?? "");
  const fields = { ...(props.value[module] ?? {}) } as Record<string, unknown>;
  if (value === "" || value == null || (Array.isArray(value) && !value.length)) delete fields[field.key];
  else Object.assign(fields, { [field.key]: value });
  const next = { ...props.value };
  if (Object.keys(fields).length) Object.assign(next, { [module]: fields });
  else delete next[module];
  emit("update:value", next);
}
</script>

<template>
  <div class="space-y-5">
    <section v-for="module in modules" :key="module.key" class="rounded-lg border border-studio-line p-4 sm:p-5">
      <h5 class="text-[14px] font-semibold leading-5 text-studio-text"><AccountFieldLabel :label="module.label" :help="module.description" /></h5>
      <div class="mt-5 grid grid-cols-1 items-start gap-x-6 gap-y-4 md:grid-cols-2">
        <AppFormItem v-for="field in module.fields" :key="field.key" :label="field.label">
          <AppInputNumber v-if="field.input === 'count'" :value="Number(fieldValue(module.key, field)) || null"
            :min="1" :max="20" :precision="0" :disabled="disabled" :placeholder="field.placeholder"
            @update:value="updateField(module.key, field, $event)" />
          <AppSelect v-else-if="field.input === 'ratio'" :value="fieldValue(module.key, field)" :options="ACCOUNT_IMAGE_RATIO_OPTIONS"
            :disabled="disabled" :placeholder="field.placeholder" @update:value="updateField(module.key, field, $event)" />
          <AppTextarea v-else-if="field.input === 'lines'" :value="String(fieldValue(module.key, field) || '')" :rows="3"
            :maxlength="1299" :disabled="disabled" :placeholder="field.placeholder" @update:value="updateField(module.key, field, $event)" />
          <AppAutoComplete v-else-if="field.options" :value="fieldValue(module.key, field)"
            :options="field.options.map((value) => ({ label: value, value }))" :maxlength="1000" :disabled="disabled"
            :aria-label="field.label" :placeholder="`选择或输入${field.label}`" @update:value="updateField(module.key, field, $event)" />
          <AppInput v-else :value="fieldValue(module.key, field)" :maxlength="1000" :disabled="disabled" :placeholder="field.placeholder"
            @update:value="updateField(module.key, field, $event)" />
        </AppFormItem>
      </div>
    </section>
  </div>
</template>
