<script setup lang="ts">
import { computed, useAttrs } from "vue";
import { CircleAlert, CircleCheck, CircleX, Info } from "lucide-vue-next";
import { cn } from "@/shared/lib/cn";
import { presentUserMessage } from "@/shared/lib/messagePresentation";

defineOptions({ name: "AppAlert" });

const props = withDefaults(
  defineProps<{
    description?: string | undefined;
    fullWidth?: boolean | undefined;
    message?: string | undefined;
    showIcon?: boolean | undefined;
    type?: "success" | "info" | "warning" | "error" | undefined;
  }>(),
  {
    fullWidth: false,
    showIcon: false,
    type: "info",
  }
);

const attrs = useAttrs();
const messagePresentation = computed(() => presentUserMessage(props.message));
const alertIcon = computed(() => ({
  error: CircleX,
  info: Info,
  success: CircleCheck,
  warning: CircleAlert,
})[props.type]);
const alertClass = computed(() =>
  cn(
    "app-alert rounded-studioSm border px-4 py-3 text-sm leading-5",
    props.fullWidth && "app-alert--full-width",
    props.type === "error" && "border-red-200 bg-red-50 text-studio-red",
    props.type === "warning" && "border-amber-200 bg-amber-50 text-studio-amber",
    props.type === "success" && "border-green-200 bg-green-50 text-studio-success",
    props.type === "info" && "border-studio-line bg-white text-studio-secondary",
    attrs.class as string
  )
);
</script>

<template>
  <div
    v-bind="{ ...$attrs, class: undefined }"
    :class="alertClass"
    :role="type === 'error' || type === 'warning' ? 'alert' : 'status'"
  >
    <component
      :is="alertIcon"
      v-if="showIcon"
      class="app-alert-icon"
      aria-hidden="true"
    />
    <div class="app-alert-content">
      <strong v-if="messagePresentation.summary" class="block text-studio-text">
        {{ messagePresentation.summary }}
      </strong>
      <p v-if="description" class="mt-1">{{ description }}</p>
      <details v-if="messagePresentation.details.length" class="app-alert-details">
        <summary>查看详情</summary>
        <ul>
          <li v-for="detail in messagePresentation.details" :key="detail">{{ detail }}</li>
          <li v-if="messagePresentation.omittedDetailCount">
            另有 {{ messagePresentation.omittedDetailCount }} 项未展示
          </li>
        </ul>
      </details>
      <slot />
    </div>
  </div>
</template>

<style scoped>
.app-alert {
  display: flex;
  width: fit-content;
  min-width: min(280px, calc(100vw - 32px));
  max-width: min(560px, calc(100vw - 32px));
  align-items: flex-start;
  gap: 10px;
  margin-inline: auto;
}

.app-alert--full-width {
  width: 100%;
  min-width: 0;
  max-width: none;
  margin-inline: 0;
}

.app-alert-icon {
  width: 20px;
  height: 20px;
  flex: 0 0 auto;
}

.app-alert-content {
  min-width: 0;
  overflow-wrap: anywhere;
}

.app-alert-details {
  margin-top: 6px;
  color: currentcolor;
  font-size: 12px;
  line-height: 16px;
}

.app-alert-details summary {
  width: fit-content;
  color: var(--studio-ui-text-secondary);
  cursor: pointer;
  font-weight: 500;
}

.app-alert-details ul {
  max-height: 160px;
  padding-left: 18px;
  margin: 6px 0 0;
  overflow-y: auto;
}

.app-alert-details li + li {
  margin-top: 4px;
}
</style>
