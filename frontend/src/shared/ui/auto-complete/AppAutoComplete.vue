<script setup lang="ts">
import { computed, ref, useAttrs, watch } from "vue";
import { ChevronDown } from "lucide-vue-next";

import { Input as ShadcnInput } from "@/shared/ui/shadcn/input";
import { Popover, PopoverAnchor, PopoverContent } from "@/shared/ui/shadcn/popover";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppAutoComplete", inheritAttrs: false });

interface AutoCompleteOption {
  disabled?: boolean | undefined;
  label?: string | undefined;
  value?: unknown | undefined;
}

const props = withDefaults(
  defineProps<{
    disabled?: boolean | undefined;
    options?: AutoCompleteOption[] | undefined;
    placeholder?: string | undefined;
    popupClassName?: string | undefined;
    size?: "small" | "middle" | "large" | undefined;
    value?: unknown | undefined;
  }>(),
  {
    options: () => [],
  }
);

const emit = defineEmits<{
  "update:value": [value: string];
  change: [value: string];
  search: [value: string];
  keydown: [event: KeyboardEvent];
}>();

const attrs = useAttrs();
const open = ref(false);
const activeIndex = ref(-1);
const filterText = ref("");
const filtering = ref(false);
const triggerRef = ref<HTMLElement | null>(null);
const selectedText = computed(() => String(props.value ?? ""));
const enabledOptions = computed(() => props.options.filter((item) => !item.disabled));
const visibleOptions = computed(() => {
  const keyword = filtering.value ? filterText.value.trim().toLowerCase() : "";
  if (!keyword) return enabledOptions.value;
  const matched = enabledOptions.value.filter((item) => optionText(item).toLowerCase().includes(keyword));
  return matched.length ? matched : enabledOptions.value;
});
const inputClass = computed(() =>
  cn(
    "app-auto-complete-input pr-9",
    props.size === "large" ? "h-11" : props.size === "small" ? "h-8" : "h-10",
    attrs.class as string
  )
);
const popupClass = computed(() =>
  cn(
    "z-[160] max-h-72 min-w-[240px] w-[--reka-popover-trigger-width] overflow-auto rounded-studioMd border border-studio-line bg-white p-1 text-studio-text shadow-studioSoft",
    props.popupClassName
  )
);

function optionText(option: AutoCompleteOption) {
  return String(option.label || option.value || "");
}

function openAllOptions() {
  if (props.disabled) return;
  filtering.value = false;
  filterText.value = "";
  if (!open.value) {
    open.value = true;
  }
}

function closeDropdown() {
  open.value = false;
  activeIndex.value = -1;
  filtering.value = false;
  filterText.value = "";
}

function updateText(value: string) {
  activeIndex.value = -1;
  filtering.value = true;
  filterText.value = value;
  emit("update:value", value);
  emit("search", value);
  if (!open.value) {
    open.value = true;
  }
}

function handleInput(value: string | number) {
  updateText(String(value));
}

function selectOption(option: AutoCompleteOption) {
  if (option.disabled) return;
  const text = optionText(option);
  emit("update:value", text);
  emit("change", text);
  emit("search", text);
  closeDropdown();
  const input = triggerRef.value?.querySelector("input");
  if (input instanceof HTMLInputElement) {
    input.blur();
  }
}

function commitCurrentValue() {
  const text = selectedText.value;
  emit("change", text);
}

function moveActive(step: number) {
  if (!open.value) openAllOptions();
  const total = visibleOptions.value.length;
  if (!total) return;
  activeIndex.value = activeIndex.value < 0 ? (step > 0 ? 0 : total - 1) : (activeIndex.value + step + total) % total;
}

function handleKeydown(event: KeyboardEvent) {
  if (props.disabled || event.isComposing) return;
  if (event.key === "ArrowDown") {
    event.preventDefault();
    moveActive(1);
    return;
  }
  if (event.key === "ArrowUp") {
    event.preventDefault();
    moveActive(-1);
    return;
  }
  if (event.key === "Enter" && open.value && activeIndex.value >= 0) {
    event.preventDefault();
    const option = visibleOptions.value[activeIndex.value];
    if (option) selectOption(option);
    return;
  }
  if (event.key === "Escape") {
    closeDropdown();
  }
  emit("keydown", event);
}

function preventTriggerDismiss(event: Event) {
  const target = event.target;
  if (target instanceof Node && triggerRef.value?.contains(target)) {
    event.preventDefault();
  }
}

watch(visibleOptions, (items) => {
  if (!items.length) {
    activeIndex.value = -1;
  } else if (activeIndex.value >= items.length) {
    activeIndex.value = 0;
  }
});
</script>

<template>
  <Popover v-model:open="open">
    <!-- Keep the native ref outside as-child slot cloning so input interaction is recognized as inside the anchor. -->
    <PopoverAnchor>
      <span ref="triggerRef" class="app-auto-complete-trigger">
        <ShadcnInput
          v-bind="{ ...$attrs, class: undefined }"
          :class="inputClass"
          :model-value="selectedText"
          :placeholder="placeholder"
          :disabled="disabled"
          role="combobox"
          :aria-expanded="open"
          :aria-autocomplete="'list'"
          @update:model-value="handleInput"
          @focus="openAllOptions"
          @click="openAllOptions"
          @change="commitCurrentValue"
          @keydown="handleKeydown"
        />
        <button
          type="button"
          class="app-auto-complete-toggle"
          tabindex="-1"
          :disabled="disabled"
          :aria-label="open ? '收起选项' : '展开选项'"
          @pointerdown.prevent
          @click="open ? closeDropdown() : openAllOptions()"
        >
          <ChevronDown />
        </button>
      </span>
    </PopoverAnchor>
    <PopoverContent
      side="bottom"
      align="start"
      :side-offset="6"
      :class="popupClass"
      @open-auto-focus.prevent
      @close-auto-focus.prevent
      @pointer-down-outside="preventTriggerDismiss"
      @focus-outside="preventTriggerDismiss"
      @interact-outside="preventTriggerDismiss"
    >
      <button
        v-for="(option, index) in visibleOptions"
        :key="`${String(option.value)}-${index}`"
        type="button"
        class="app-auto-complete-option"
        :class="{ active: activeIndex === index }"
        @mouseenter="activeIndex = index"
        @mousedown.prevent="selectOption(option)"
      >
        {{ optionText(option) }}
      </button>
      <div v-if="!visibleOptions.length" class="app-auto-complete-empty">暂无选项</div>
    </PopoverContent>
  </Popover>
</template>

<style scoped>
.app-auto-complete-trigger {
  position: relative;
  display: inline-flex;
  width: 100%;
  align-items: center;
}

.app-auto-complete-input {
  color: #111827;
  font-size: 14px;
  line-height: 20px;
}

.app-auto-complete-input::placeholder {
  color: rgb(15 23 42 / 38%);
}

.app-auto-complete-input:-webkit-autofill,
.app-auto-complete-input:-webkit-autofill:hover,
.app-auto-complete-input:-webkit-autofill:focus {
  box-shadow: 0 0 0 1000px #fff inset !important;
  -webkit-text-fill-color: #111827 !important;
  caret-color: #111827;
}

.app-auto-complete-toggle {
  position: absolute;
  right: 10px;
  display: inline-flex;
  width: 22px;
  height: 22px;
  align-items: center;
  justify-content: center;
  border: 0;
  background: transparent;
  color: rgb(15 23 42 / 42%);
  cursor: pointer;
}

.app-auto-complete-toggle:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}

.app-auto-complete-toggle svg {
  width: 16px;
  height: 16px;
}

.app-auto-complete-option {
  display: flex;
  width: 100%;
  min-height: 36px;
  align-items: center;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: #111827;
  cursor: pointer;
  font-size: 14px;
  line-height: 20px;
  padding: 8px 10px;
  text-align: left;
}

.app-auto-complete-option:hover,
.app-auto-complete-option.active {
  background: #f5f5f7;
}

.app-auto-complete-empty {
  padding: 8px 10px;
  color: rgb(15 23 42 / 46%);
  font-size: 14px;
  line-height: 20px;
}
</style>
