<script setup lang="ts">
type InspectorTab = {
  key: string;
  label: string;
};

interface InspectorTabsProps {
  activeKey?: string | undefined;
  tabs?: InspectorTab[] | undefined;
}

withDefaults(defineProps<InspectorTabsProps>(), {
  activeKey: "",
  tabs: () => [],
});

const emit = defineEmits<{
  "update:activeKey": [key: string];
}>();
</script>

<template>
  <aside class="inspector-tabs">
    <div class="inspector-tabs__nav">
      <button
        v-for="tab in tabs"
        :key="tab.key"
        type="button"
        :class="{ active: tab.key === activeKey }"
        @click="emit('update:activeKey', tab.key)"
      >
        {{ tab.label }}
      </button>
    </div>
    <div class="inspector-tabs__body">
      <slot :name="activeKey"></slot>
    </div>
  </aside>
</template>
