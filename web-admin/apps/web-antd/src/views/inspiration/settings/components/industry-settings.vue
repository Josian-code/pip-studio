<script setup lang="ts">
import { ref } from 'vue';
import { Alert, Button, Input, Select, Table, Tag, Tooltip } from 'ant-design-vue';
import { FlaskConical, Pencil, Plus, RefreshCw } from 'lucide-vue-next';
import type { AdminIndustry } from '#/features/inspiration/api';
import { useAdminIndustryRuntime } from '#/features/inspiration/model/runtime/useAdminIndustryRuntime';
import IndustryEditor from './industry-editor.vue';
import ConfigHelp from './config-help.vue';
const { rows, total, keyword, enabled, page, pageSize, loading, error, load, search, paginate } =
  useAdminIndustryRuntime();
const editing = ref<AdminIndustry | null>(null);
const editorOpen = ref(false);
const testing = ref(false);
function edit(row: AdminIndustry | null, test = false) {
  editing.value = row;
  testing.value = test;
  editorOpen.value = true;
}
const columns = [
  { title: '行业', key: 'name', width: 220, fixed: 'left' as const },
  { title: '状态', key: 'status', width: 90 },
  { title: '前台显示', key: 'visible', width: 100 },
  { title: '包含词', key: 'keywords', width: 100 },
  { title: '排除词', key: 'excludedKeywords', width: 100 },
  { title: '前台排序', dataIndex: 'sortOrder', width: 100 },
  { title: '同分优先级', dataIndex: 'matchPriority', width: 110 },
  { title: '操作', key: 'actions', width: 70, fixed: 'right' as const },
];
</script>
<template>
  <div class="min-w-0">
    <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
      <div class="flex min-w-0 flex-wrap gap-3">
        <Input.Search
          v-model:value="keyword"
          placeholder="搜索行业名称"
          aria-label="搜索行业名称"
          class="w-60! max-w-full!"
          allow-clear
          @search="search"
        />
        <Select
          v-model:value="enabled"
          placeholder="全部状态"
          aria-label="行业状态"
          allow-clear
          class="w-32!"
          :options="[
            { label: '已启用', value: 'active' },
            { label: '已停用', value: 'disabled' },
          ]"
          @change="search"
        />
      </div>
      <div class="flex flex-wrap items-center gap-2">
        <ConfigHelp
          label="行业目录"
          text="管理热榜内容的行业标签，不修改订阅目录分类。名称、排序和显示在重新读取前台数据时生效；词库用于下一批分类，不全量重写历史。"
        />
        <Tooltip title="刷新行业目录"
          ><Button :loading="loading" aria-label="刷新行业目录" @click="load"
            ><RefreshCw :size="16" /></Button
        ></Tooltip>
        <Button @click="edit(null, true)"
          ><template #icon><FlaskConical :size="16" class="mr-1 inline-block" /></template
          >试分类</Button
        >
        <Button type="primary" @click="edit(null)"
          ><template #icon><Plus :size="16" class="mr-1 inline-block" /></template>新增行业</Button
        >
      </div>
    </div>
    <Alert v-if="error" :message="error" type="error" show-icon class="mb-4"
      ><template #action><Button @click="load">重试</Button></template></Alert
    >
    <Table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      row-key="industryId"
      :scroll="{ x: 990 }"
      :pagination="{ current: page, pageSize, total, showSizeChanger: true, onChange: paginate }"
    >
      <template #bodyCell="{ column, record }">
        <div v-if="column.key === 'name'" class="min-w-0">
          <span class="font-medium">{{ record.name }}</span>
          <ConfigHelp v-if="record.description" :label="record.name" :text="record.description" />
        </div>
        <Tag v-else-if="column.key === 'status'" :color="record.enabled ? 'green' : undefined">{{
          record.enabled ? '已启用' : '已停用'
        }}</Tag>
        <span v-else-if="column.key === 'visible'">{{
          record.enabled && record.visible ? '显示' : '隐藏'
        }}</span>
        <span v-else-if="['keywords', 'excludedKeywords'].includes(String(column.key))">{{
          record[String(column.key)].length
        }}</span>
        <Tooltip v-else-if="column.key === 'actions'" title="编辑行业">
          <Button
            type="link"
            :aria-label="`编辑${record.name}`"
            @click="edit(record as AdminIndustry)"
            ><Pencil :size="16"
          /></Button>
        </Tooltip>
      </template>
    </Table>
    <IndustryEditor v-model:open="editorOpen" :row="editing" :testing="testing" @saved="load" />
  </div>
</template>
