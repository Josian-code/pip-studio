<script setup lang="ts">
import { Button, Tooltip } from 'ant-design-vue';
import { CircleHelp } from 'lucide-vue-next';

defineProps<{ label: string; text?: string | null }>();
</script>

<template>
  <Tooltip
    v-if="text"
    :title="text"
    :trigger="['hover', 'focus', 'click']"
    :overlay-style="{ maxWidth: 'min(320px, calc(100vw - 32px))' }"
  >
    <Button
      type="text"
      class="h-6! w-6! shrink-0 p-0! text-muted-foreground!"
      :aria-label="`${label}说明`"
      @click.stop
    >
      <CircleHelp :size="14" />
    </Button>
  </Tooltip>
</template>
