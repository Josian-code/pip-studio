<script setup lang="ts">
import { Tooltip } from 'ant-design-vue';
import { CircleHelp } from 'lucide-vue-next';

defineProps<{ label: string; help: string }>();
</script>

<template>
  <span class="inline-flex items-center gap-1">
    {{ label }}
    <Tooltip :title="help" :trigger="['hover', 'focus', 'click']">
      <button
        type="button"
        class="inline-flex size-5 shrink-0 items-center justify-center border-0 bg-transparent p-0 text-muted-foreground"
        :aria-label="`${label}说明`"
        @click.stop
      >
        <CircleHelp :size="14" />
      </button>
    </Tooltip>
  </span>
</template>
