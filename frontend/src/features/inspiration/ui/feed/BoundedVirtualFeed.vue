<script setup lang="ts" generic="T">
import { computed, nextTick, onMounted, ref, watch } from "vue";
import type { ComponentPublicInstance } from "vue";
import { useElementSize, useEventListener, useWindowSize } from "@vueuse/core";
import { useVirtualizer } from "@tanstack/vue-virtual";

const STATIC_RENDER_LIMIT = 120;

const props = withDefaults(defineProps<{
  className: string;
  estimateSize: number;
  gap?: number;
  itemKey: (item: T, index: number) => string | number;
  items: T[];
  maxLanes?: number;
  mediaAspectRatio?: number;
  overscan?: number;
}>(), {
  gap: 0,
  maxLanes: 1,
  mediaAspectRatio: 0,
  overscan: 8,
});

const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
}>();

defineSlots<{
  default(props: { index: number; item: T }): unknown;
}>();

const rootRef = ref<HTMLElement | null>(null);
const scrollElementRef = ref<HTMLElement | null>(null);
const scrollMargin = ref(0);
const { width: rootWidth } = useElementSize(rootRef);
const { width: viewportWidth } = useWindowSize();
const lanes = computed(() => {
  if (props.maxLanes <= 1) return 1;
  if (viewportWidth.value <= 420) return 1;
  if (viewportWidth.value <= 640) return Math.min(props.maxLanes, 2);
  if (viewportWidth.value <= 900) return Math.min(props.maxLanes, 3);
  return props.maxLanes;
});
const laneWidth = computed(() => {
  const width = Math.max(1, rootWidth.value || viewportWidth.value);
  return Math.max(1, (width - props.gap * (lanes.value - 1)) / lanes.value);
});
const estimatedItemSize = computed(() => props.mediaAspectRatio > 0
  ? laneWidth.value / props.mediaAspectRatio + 52
  : props.estimateSize);
function itemAt(index: number): T {
  return props.items[index] as T;
}

const virtualizer = useVirtualizer<HTMLElement, HTMLElement>(computed(() => ({
  count: props.items.length,
  estimateSize: () => estimatedItemSize.value,
  gap: props.gap,
  getScrollElement: () => scrollElementRef.value,
  getItemKey: (index: number) => props.itemKey(itemAt(index), index),
  lanes: lanes.value,
  overscan: props.overscan,
  scrollMargin: scrollMargin.value,
})));
const virtualItems = computed(() => virtualizer.value.getVirtualItems());
const virtualizationEnabled = computed(() => props.items.length > STATIC_RENDER_LIMIT);
const rootStyle = computed(() => virtualizationEnabled.value
  ? { height: `${virtualizer.value.getTotalSize()}px` }
  : {
      display: "grid",
      gap: `${props.gap}px`,
      gridTemplateColumns: `repeat(${lanes.value}, minmax(0, 1fr))`,
      height: "auto",
    });
const renderedKeys = computed(() => virtualizationEnabled.value
  ? virtualItems.value.map((item) => props.itemKey(itemAt(item.index), item.index))
  : props.items.map((item, index) => props.itemKey(item, index)));
let renderModeScrollTop = 0;

function itemStyle(start: number, lane: number) {
  return {
    left: `${lane * (laneWidth.value + props.gap)}px`,
    transform: `translateY(${start - scrollMargin.value}px)`,
    width: `${laneWidth.value}px`,
  };
}

function staticItemStyle() {
  return {
    left: "auto",
    position: "relative" as const,
    transform: "none",
    width: "auto",
  };
}

function measureElement(element: Element | ComponentPublicInstance | null) {
  if (element instanceof HTMLElement) {
    virtualizer.value.measureElement(element);
  }
}

function updateScrollMargin() {
  if (!rootRef.value || !scrollElementRef.value) return;
  const rootRect = rootRef.value.getBoundingClientRect();
  const scrollRect = scrollElementRef.value.getBoundingClientRect();
  scrollMargin.value = rootRect.top - scrollRect.top + scrollElementRef.value.scrollTop;
}

function resolveScrollElement() {
  if (!rootRef.value || typeof document === "undefined") return null;
  return rootRef.value.closest<HTMLElement>(".studio-content")
    || (document.scrollingElement as HTMLElement | null)
    || document.documentElement;
}

async function refreshLayout() {
  await nextTick();
  updateScrollMargin();
  virtualizer.value.measure();
}

onMounted(async () => {
  scrollElementRef.value = resolveScrollElement();
  await refreshLayout();
});
useEventListener(window, "resize", refreshLayout, { passive: true });
watch(
  () => [props.items.length, lanes.value, rootWidth.value],
  refreshLayout
);
watch(
  virtualizationEnabled,
  async (enabled, wasEnabled) => {
    if (!enabled || wasEnabled) return;
    const scrollElement = scrollElementRef.value;
    renderModeScrollTop = scrollElement?.scrollTop || 0;
    await refreshLayout();
    await nextTick();
    if (
      scrollElement
      && renderModeScrollTop > 0
      && scrollElement.scrollTop < renderModeScrollTop
    ) {
      scrollElement.scrollTop = renderModeScrollTop;
    }
    renderModeScrollTop = 0;
  },
  { flush: "pre" }
);
watch(
  renderedKeys,
  (keys) => emit("windowChange", keys),
  { immediate: true }
);
</script>

<template>
  <div ref="rootRef" :class="[className, 'inspiration-virtual-feed']" :style="rootStyle">
    <template v-if="!virtualizationEnabled">
      <div
        v-for="(item, index) in items"
        :key="String(itemKey(item, index))"
        class="inspiration-virtual-item"
        :data-index="index"
        :style="staticItemStyle()"
      >
        <slot :index="index" :item="item" />
      </div>
    </template>
    <template v-else>
      <div
        v-for="virtualItem in virtualItems"
        :key="String(virtualItem.key)"
        :ref="measureElement"
        class="inspiration-virtual-item"
        :data-index="virtualItem.index"
        :style="itemStyle(virtualItem.start, virtualItem.lane)"
      >
        <slot :index="virtualItem.index" :item="itemAt(virtualItem.index)" />
      </div>
    </template>
  </div>
</template>
