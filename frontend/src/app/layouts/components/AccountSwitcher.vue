<script setup lang="ts">
import { AppSelect } from "@/shared/ui";
import type { ShellHeaderAccountOption, ShellLayoutAccountId } from "../types";

interface AccountSwitcherProps {
  activeId?: ShellLayoutAccountId | null | undefined;
  activeLabel?: string | undefined;
  authenticated?: boolean | undefined;
  options?: ShellHeaderAccountOption[] | undefined;
  switching?: boolean | undefined;
}

withDefaults(defineProps<AccountSwitcherProps>(), {
  activeId: null,
  activeLabel: "未选择平台账号",
  authenticated: false,
  options: () => [],
  switching: false,
});

const emit = defineEmits<{
  "switch-account": [accountId: ShellLayoutAccountId];
}>();

function isAccountId(value: unknown): value is ShellLayoutAccountId {
  return typeof value === "string" || typeof value === "number";
}

function handleAccountChange(value: unknown) {
  if (isAccountId(value)) {
    emit("switch-account", value);
  }
}
</script>

<template>
  <div v-if="authenticated" class="studio-header-account-switch">
    <span>当前平台账号</span>
    <AppSelect
      v-if="options.length"
      class="studio-account-select"
      :value="activeId"
      size="large"
      :options="options"
      :loading="switching"
      @change="handleAccountChange"
    />
    <div v-else class="studio-account-fallback">{{ activeLabel }}</div>
  </div>
</template>
