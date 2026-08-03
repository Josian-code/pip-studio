<script setup lang="ts" generic="T extends object">
import { computed } from "vue";

import { AppEmpty } from "@/shared/ui/feedback";
import type { AppDataTableColumn } from "./types";

defineOptions({ name: "AppDataTable" });

const props = withDefaults(
  defineProps<{
    columns: AppDataTableColumn[];
    emptyText?: string | undefined;
    loading?: boolean | undefined;
    minWidth?: number | string | undefined;
    rowKey?: string | ((record: T, index: number) => string | number) | undefined;
    rows?: T[] | undefined;
    selectable?: boolean | undefined;
    selectedRowKeys?: Array<string | number> | undefined;
  }>(),
  {
    emptyText: "暂无数据",
    minWidth: 960,
    rowKey: "id",
    rows: () => [],
    selectable: false,
    selectedRowKeys: () => [],
  },
);

const emit = defineEmits<{
  (event: "update:selectedRowKeys", value: Array<string | number>): void;
}>();

const tableStyle = computed(() => ({
  minWidth: sizeValue(props.minWidth),
}));

function sizeValue(value: number | string | undefined) {
  if (value === undefined || value === null || value === "") return undefined;
  return typeof value === "number" ? `${value}px` : value;
}

function columnStyle(column: AppDataTableColumn) {
  return {
    minWidth: sizeValue(column.minWidth),
    textAlign: column.align || "left",
    width: sizeValue(column.width),
  };
}

function fieldValue(record: T, key: string): unknown {
  return (record as Record<string, unknown>)[key];
}

function recordKey(record: T, index: number) {
  if (typeof props.rowKey === "function") return props.rowKey(record, index);
  const key = props.rowKey || "id";
  return String(fieldValue(record, key) ?? index);
}

function cellValue(record: T, key: string) {
  return fieldValue(record, key);
}

const selectedKeySet = computed(() => new Set(props.selectedRowKeys.map((key) => String(key))));
const visibleKeys = computed(() => props.rows.map((record, index) => String(recordKey(record, index))));
const allVisibleSelected = computed(() => visibleKeys.value.length > 0 && visibleKeys.value.every((key) => selectedKeySet.value.has(key)));
const someVisibleSelected = computed(() => visibleKeys.value.some((key) => selectedKeySet.value.has(key)));

function emitSelection(keys: Set<string>) {
  emit("update:selectedRowKeys", Array.from(keys));
}

function toggleRow(record: T, index: number, checked: boolean) {
  const next = new Set(selectedKeySet.value);
  const key = String(recordKey(record, index));
  if (checked) next.add(key);
  else next.delete(key);
  emitSelection(next);
}

function toggleVisible(checked: boolean) {
  const next = new Set(selectedKeySet.value);
  visibleKeys.value.forEach((key) => {
    if (checked) next.add(key);
    else next.delete(key);
  });
  emitSelection(next);
}

function isChecked(event: Event) {
  return (event.target as HTMLInputElement | null)?.checked === true;
}
</script>

<template>
  <div class="app-data-table" :aria-busy="loading">
    <div v-if="rows.length || loading" class="app-data-table-scroll">
      <table class="app-data-table-table" :style="tableStyle">
        <thead>
          <tr>
            <th v-if="selectable" class="app-data-table-selection-cell">
              <input
                type="checkbox"
                aria-label="选择当前页全部行"
                :checked="allVisibleSelected"
                :indeterminate="someVisibleSelected && !allVisibleSelected"
                @change="toggleVisible(isChecked($event))"
              />
            </th>
            <th v-for="column in columns" :key="column.key" :style="columnStyle(column)">
              {{ column.title }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(record, rowIndex) in rows" :key="recordKey(record, rowIndex)">
            <td v-if="selectable" class="app-data-table-selection-cell">
              <input
                type="checkbox"
                :aria-label="`选择第 ${rowIndex + 1} 行`"
                :checked="selectedKeySet.has(String(recordKey(record, rowIndex)))"
                @change="toggleRow(record, rowIndex, isChecked($event))"
              />
            </td>
            <td v-for="column in columns" :key="column.key" :style="columnStyle(column)">
              <slot
                :name="`cell-${column.key}`"
                :column="column"
                :index="rowIndex"
                :record="record"
                :value="cellValue(record, column.key)"
              >
                {{ cellValue(record, column.key) ?? "-" }}
              </slot>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <AppEmpty v-else-if="!loading" :description="emptyText" />
  </div>
</template>

<style scoped>
.app-data-table {
  min-width: 0;
}

.app-data-table-scroll {
  width: 100%;
  min-width: 0;
  overflow-x: auto;
  border: 1px solid rgb(232 234 239);
  border-radius: 8px;
  background: rgb(255 255 255);
}

.app-data-table-table {
  width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
}

.app-data-table-table th,
.app-data-table-table td {
  border-bottom: 1px solid rgb(232 234 239);
  padding: 10px 12px;
  text-align: left;
  vertical-align: top;
}

.app-data-table-selection-cell {
  width: 42px;
  min-width: 42px;
  padding-right: 6px !important;
  padding-left: 12px !important;
  text-align: center !important;
  vertical-align: middle !important;
}

.app-data-table-selection-cell input {
  width: 15px;
  height: 15px;
  margin: 0;
  accent-color: #2563eb;
}

.app-data-table-table th {
  background: rgb(248 249 252);
  color: rgb(95 95 105);
  font-size: 12px;
  font-weight: 600;
  line-height: 16px;
}

.app-data-table-table td {
  color: rgb(45 45 52);
  font-size: 14px;
  line-height: 20px;
}

.app-data-table-table tbody tr:hover {
  background: rgb(250 250 252);
}

.app-data-table-table tbody tr:last-child td {
  border-bottom: 0;
}
</style>
