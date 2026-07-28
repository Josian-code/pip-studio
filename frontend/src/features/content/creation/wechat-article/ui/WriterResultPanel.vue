<script setup lang="ts">
import { computed } from "vue";

import type { CssClassValue } from "../types/articleWriterViewTypes";

type WriterResultPanelVariant = "components" | "preview" | "plan" | string;

interface WriterResultPanelProps {
  title: string;
  subtitle?: string | undefined;
  variant?: WriterResultPanelVariant | undefined;
  bodyClass?: CssClassValue | undefined;
}

const props = withDefaults(defineProps<WriterResultPanelProps>(), {
  subtitle: "",
  variant: "preview",
  bodyClass: "",
});

const panelClass = computed(() => ["writer-result-panel", `writer-${props.variant}-result-panel`]);
</script>

<template>
  <section :class="panelClass">
    <div class="writer-result-panel-head">
      <div>
        <strong>{{ title }}</strong>
        <span v-if="subtitle">{{ subtitle }}</span>
      </div>
      <slot name="actions"></slot>
    </div>
    <div class="writer-result-panel-body" :class="bodyClass">
      <slot></slot>
    </div>
  </section>
</template>

<style scoped src="../styles/WriterResultPanel.css"></style>
