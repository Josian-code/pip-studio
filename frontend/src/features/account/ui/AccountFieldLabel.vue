<script setup lang="ts">
import { CircleHelp } from "lucide-vue-next";
import { AppTooltip } from "@/shared/ui";
defineProps<{ label: string; help?: string | null | undefined; required?: boolean }>();
</script>

<template>
  <span class="inline-flex items-center gap-1.5">
    {{ label }}<span v-if="required" class="text-red-500" aria-label="必填">*</span>
    <AppTooltip v-if="help" :title="help" as-child>
      <button type="button" :aria-label="`${label}填写说明`" class="inline-flex text-studio-secondary"><CircleHelp :size="14" /></button>
    </AppTooltip>
  </span>
</template>
