<script setup lang="ts">
import { VueDatePicker } from "@vuepic/vue-datepicker";
import "@vuepic/vue-datepicker/dist/main.css";
import { zhCN } from "date-fns/locale";
import { CalendarClock } from "lucide-vue-next";
import { computed, useAttrs } from "vue";
import { VueScrollPicker, type VueScrollPickerValue } from "vue-scroll-picker";
import "vue-scroll-picker/style.css";

import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppDateTimePicker", inheritAttrs: false });

const props = withDefaults(
  defineProps<{
    ariaLabel?: string | undefined;
    disabled?: boolean | undefined;
    placeholder?: string | undefined;
    value?: string | null | undefined;
  }>(),
  {
    placeholder: "选择时间",
  }
);

const emit = defineEmits<{
  "update:value": [value: string];
  change: [value: string];
}>();

const attrs = useAttrs();
const currentYear = new Date().getFullYear();
const modelFormat = "yyyy-MM-dd'T'HH:mm:ss";
const hourOptions = createTimeOptions(24);
const minuteOptions = createTimeOptions(60);
const secondOptions = createTimeOptions(60);
const rootClass = computed(() => cn("app-date-time-picker", attrs.class as string));
const pickerValue = computed<string | null>({
  get: () => normalizeValue(props.value) || null,
  set: (value) => emitValue(value),
});

const formats = {
  day: "d",
  input: "yyyy-MM-dd HH:mm:ss",
  month: "M月",
  preview: "yyyy-MM-dd HH:mm:ss",
  quarter: "QQQ",
  weekDay: "EEEEE",
  year: "yyyy年",
};

const timeConfig = {
  enableMinutes: true,
  enableSeconds: true,
  enableTimePicker: true,
  is24: true,
};

const actionRow = {
  cancelBtnLabel: "取消",
  nowBtnLabel: "现在",
  selectBtnLabel: "确定",
  showCancel: true,
  showNow: true,
  showPreview: false,
  showSelect: true,
};

const inputAttrs = {
  alwaysClearable: false,
  autocomplete: "off",
  clearable: true,
  required: false,
};

const ariaLabels = computed(() => ({
  calendarIcon: "打开日期时间选择器",
  clearInput: "清除日期时间",
  input: props.ariaLabel || props.placeholder,
  openMonthsOverlay: "选择月份",
  openYearsOverlay: "选择年份",
}));

function emitValue(value?: string | null) {
  const normalized = normalizeValue(value);
  emit("update:value", normalized);
  emit("change", normalized);
}

function normalizeValue(value?: string | null) {
  if (!value) return "";
  if (/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(value)) return `${value}:00`;
  return value;
}

type TimePart = "hours" | "minutes" | "seconds";
type TimeState = Record<TimePart, number | number[]>;
type TimeUpdater = (time: TimeState) => void;

function createTimeOptions(size: number) {
  return Array.from({ length: size }, (_, value) => ({
    name: String(value).padStart(2, "0"),
    value,
  }));
}

function readTimePart(value: number | number[]) {
  return Array.isArray(value) ? Number(value[0] ?? 0) : Number(value);
}

function updateTimePart(
  time: TimeState,
  updateTime: TimeUpdater,
  part: TimePart,
  value: VueScrollPickerValue
) {
  if (typeof value !== "number") return;
  updateTime({ ...time, [part]: value });
}
</script>

<template>
  <span :class="rootClass">
    <VueDatePicker
      v-model="pickerValue"
      :action-row="actionRow"
      :aria-labels="ariaLabels"
      :disabled="disabled"
      :floating="{
        offset: 8,
        placement: 'bottom-start',
        shift: { padding: 12 },
      }"
      :formats="formats"
      :input-attrs="inputAttrs"
      :locale="zhCN"
      :model-type="modelFormat"
      :placeholder="placeholder"
      :six-weeks="'center'"
      :time-config="timeConfig"
      :ui="{
        input: 'app-date-time-picker-input',
        menu: 'app-date-time-picker-menu',
      }"
      :week-start="1"
      :year-range="[2000, currentYear + 1]"
      teleport="body"
    >
      <template #input-icon>
        <CalendarClock aria-hidden="true" />
      </template>
      <template #clock-icon>
        <CalendarClock aria-hidden="true" />
      </template>
      <template #time-picker="{ time, updateTime }">
        <div class="app-date-time-wheel-panel" aria-label="选择时间">
          <div class="app-date-time-wheel-labels" aria-hidden="true">
            <span>时</span>
            <span>分</span>
            <span>秒</span>
          </div>
          <div class="app-date-time-wheel-columns">
            <VueScrollPicker
              :model-value="readTimePart(time.hours)"
              :options="hourOptions"
              :wheel-sensitivity="0.55"
              aria-label="小时"
              @update:model-value="updateTimePart(time, updateTime, 'hours', $event)"
            />
            <VueScrollPicker
              :model-value="readTimePart(time.minutes)"
              :options="minuteOptions"
              :wheel-sensitivity="0.55"
              aria-label="分钟"
              @update:model-value="updateTimePart(time, updateTime, 'minutes', $event)"
            />
            <VueScrollPicker
              :model-value="readTimePart(time.seconds)"
              :options="secondOptions"
              :wheel-sensitivity="0.55"
              aria-label="秒钟"
              @update:model-value="updateTimePart(time, updateTime, 'seconds', $event)"
            />
          </div>
        </div>
      </template>
    </VueDatePicker>
  </span>
</template>

<style>
.app-date-time-picker {
  display: inline-flex;
  align-items: stretch;
  height: 34px;
  min-width: 0;
}

.app-date-time-picker .dp--main {
  width: 100%;
  height: 100%;
  min-width: 0;
  font-family: inherit;
}

.app-date-time-picker .dp--input-wrap {
  height: 100%;
}

.app-date-time-picker .app-date-time-picker-input {
  width: 100%;
  height: 34px;
  min-width: 0;
  min-height: 0;
  padding: 6px 36px 6px 38px;
  box-sizing: border-box;
  border: 1px solid rgb(15 23 42 / 8%);
  border-radius: 999px;
  color: #1d1d1f;
  background: #fff;
  font-family: inherit;
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
  box-shadow: inset 0 1px 0 rgb(255 255 255 / 90%);
}

.app-date-time-picker .app-date-time-picker-input:hover {
  border-color: rgb(15 23 42 / 12%);
  background: rgb(255 255 255 / 94%);
}

.app-date-time-picker .app-date-time-picker-input:focus {
  border-color: rgb(15 23 42 / 16%);
  outline: none;
  box-shadow:
    inset 0 1px 0 rgb(255 255 255 / 90%),
    0 0 0 3px rgb(15 23 42 / 6%);
}

.app-date-time-picker .dp--input-icon {
  inset-inline-start: 12px;
  color: rgb(29 29 31 / 48%);
}

.app-date-time-picker .dp--input-icon svg,
.app-date-time-picker .dp--clear-btn svg {
  width: 16px;
  height: 16px;
  stroke-width: 2;
}

.app-date-time-picker .dp--clear-btn {
  inset-inline-end: 10px;
  color: rgb(29 29 31 / 42%);
}

.app-date-time-picker-menu {
  --dp-font-family: inherit;
  --dp-font-size: 14px;
  --dp-menu-padding: 0;
  --dp-menu-min-width: 540px;
  --dp-border-radius: 14px;
  --dp-cell-border-radius: 999px;
  --dp-primary-color: #1d1d1f;
  --dp-primary-text-color: #fff;
  --dp-hover-color: rgb(29 29 31 / 5.5%);
  --dp-hover-text-color: #1d1d1f;
  --dp-hover-icon-color: #1d1d1f;
  --dp-text-color: #1d1d1f;
  --dp-icon-color: rgb(29 29 31 / 56%);
  --dp-border-color: rgb(15 23 42 / 6%);
  --dp-menu-border-color: rgb(15 23 42 / 5%);
  --dp-secondary-color: rgb(29 29 31 / 28%);
  --dp-cell-size: 36px;
  --dp-cell-padding: 3px;
  --dp-row-margin: 3px 0;
  --dp-calendar-header-cell-padding: 6px;
  --dp-month-year-row-height: 38px;
  --dp-month-year-row-button-size: 32px;
  --dp-time-font-size: 20px;
  --dp-time-inc-dec-button-size: 28px;
  z-index: 130;
  max-width: calc(100vw - 24px);
  overflow: hidden;
  box-shadow:
    0 0 0 1px rgb(15 23 42 / 5%),
    0 18px 42px rgb(15 23 42 / 12%);
}

.app-date-time-picker-menu .dp--instance-calendar {
  display: grid;
  grid-template-columns: 302px 238px;
  align-items: stretch;
}

.app-date-time-picker-menu .dp--instance-calendar > :first-child {
  padding: 10px 12px 8px;
}

.app-date-time-picker-menu .dp--instance-calendar > :last-child {
  min-width: 0;
  min-height: 100%;
  padding: 0;
  border-left: 1px solid rgb(15 23 42 / 6%);
  display: flex;
  align-items: stretch;
  background: rgb(29 29 31 / 1.8%);
}

.app-date-time-picker-menu .dp--month-year-select-base {
  min-width: 72px;
  padding: 0 10px;
  border-radius: 9px;
  font-weight: 600;
}

.app-date-time-picker-menu .dp--month-year-wrap {
  gap: 4px;
}

.app-date-time-picker-menu .dp--calendar-header {
  font-weight: 500;
}

.app-date-time-picker-menu .dp--calendar-header-cell {
  border-bottom: 0;
  color: rgb(29 29 31 / 48%);
}

.app-date-time-picker-menu .dp--cell-inner {
  border: 0;
  font-weight: 500;
}

.app-date-time-picker-menu .dp--today {
  border: 1px solid rgb(15 23 42 / 12%);
}

.app-date-time-wheel-panel {
  width: 100%;
  height: 100%;
  min-width: 0;
  min-height: 0;
  padding: 10px 12px 8px;
  box-sizing: border-box;
  display: grid;
  grid-template-rows: 38px minmax(0, 1fr);
}

.app-date-time-wheel-labels,
.app-date-time-wheel-columns {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.app-date-time-wheel-labels {
  align-items: center;
}

.app-date-time-wheel-labels span {
  color: rgb(29 29 31 / 48%);
  font-size: 13px;
  font-weight: 600;
  line-height: 20px;
  text-align: center;
}

.app-date-time-wheel-columns {
  height: 100%;
  min-height: 0;
  align-items: stretch;
}

.app-date-time-wheel-panel .vue-scroll-picker {
  height: 100%;
  min-height: 0;
  border: 1px solid rgb(15 23 42 / 6%);
  border-radius: 10px;
  background: #fff;
  font-size: 16px;
}

.app-date-time-wheel-panel .vue-scroll-picker-rotator {
  top: calc(50% - 1em);
}

.app-date-time-wheel-panel .vue-scroll-picker-item {
  color: rgb(29 29 31 / 42%);
  font-size: 15px;
  font-weight: 500;
  line-height: 2em;
}

.app-date-time-wheel-panel .vue-scroll-picker-item[aria-selected="true"] {
  color: #1d1d1f;
  font-size: 16px;
  font-weight: 650;
}

.app-date-time-wheel-panel .vue-scroll-picker-layer-top {
  height: calc(50% - 1em);
  border-bottom-color: rgb(15 23 42 / 7%);
  background: linear-gradient(180deg, rgb(255 255 255 / 96%) 0%, rgb(255 255 255 / 52%) 100%);
}

.app-date-time-wheel-panel .vue-scroll-picker-layer-selection {
  top: calc(50% - 1em);
  bottom: calc(50% - 1em);
  background: rgb(29 29 31 / 3%);
}

.app-date-time-wheel-panel .vue-scroll-picker-layer-bottom {
  height: calc(50% - 1em);
  border-top-color: rgb(15 23 42 / 7%);
  background: linear-gradient(0deg, rgb(255 255 255 / 96%) 0%, rgb(255 255 255 / 52%) 100%);
}

.app-date-time-picker-menu .dp--overlay {
  background: #fff;
}

.app-date-time-picker-menu .dp--overlay-cell {
  border-radius: 9px;
  font-weight: 500;
}

.app-date-time-picker-menu .dp--action-row {
  min-height: 52px;
  padding: 8px 12px;
  border-top: 1px solid rgb(15 23 42 / 6%);
}

.app-date-time-picker-menu .dp--action-buttons {
  gap: 6px;
}

.app-date-time-picker-menu .dp--action-button {
  min-width: 58px;
  height: 32px;
  padding: 0 12px;
  border-radius: 999px;
  font-family: inherit;
  font-size: 14px;
  font-weight: 500;
  line-height: 32px;
}

.app-date-time-picker-menu .dp--action-cancel,
.app-date-time-picker-menu .dp--action-now {
  border: 0;
  color: rgb(29 29 31 / 66%);
  background: transparent;
}

.app-date-time-picker-menu .dp--action-select {
  border: 0;
  color: #fff;
  background: #1d1d1f;
}

@media (max-width: 600px) {
  .app-date-time-picker-menu {
    --dp-menu-min-width: min(318px, calc(100vw - 24px));
  }

  .app-date-time-picker-menu .dp--instance-calendar {
    display: block;
  }

  .app-date-time-picker-menu .dp--instance-calendar > :last-child {
    border-top: 1px solid rgb(15 23 42 / 6%);
    border-left: 0;
  }

  .app-date-time-wheel-panel {
    height: auto;
    grid-template-rows: 30px 160px;
  }

  .app-date-time-wheel-panel .vue-scroll-picker {
    height: 160px;
  }
}
</style>
