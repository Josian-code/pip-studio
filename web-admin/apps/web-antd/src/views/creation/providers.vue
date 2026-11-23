<script setup lang="ts">
import { computed, ref } from 'vue';
import { Page } from '@vben/common-ui';
import {
  Button,
  Checkbox,
  CheckboxGroup,
  Drawer,
  Form,
  FormItem,
  Input,
  Select,
  Tag,
  message,
} from 'ant-design-vue';
import { Pencil, Plus, Upload } from 'lucide-vue-next';
import { useVbenVxeGrid } from '#/adapter/vxe-table';
import { requestClient } from '#/api/request';
import {
  labels,
  types,
  type Provider,
} from '#/features/ai/api/model-providers';
import { uploadAdminPlatformLogo } from '#/features/inspiration/api';
import { getPipAssetUrl } from '#/lib/pip-entry';

const rows = ref<Provider[]>([]),
  draft = ref<Provider>(),
  original = ref<Provider>();
const saving = ref(false),
  uploading = ref(false),
  loaded = ref(false),
  customList = ref(false);
const logoInput = ref<HTMLInputElement>();
const locked = computed(() => saving.value || uploading.value);
const logo = (path: string) => getPipAssetUrl(path, import.meta.env.BASE_URL);
const protocolNames = {
  llm: ['openai', 'anthropic'],
  image: [
    'openai',
    'doubao',
    'gemini',
    'dashscope',
    'minimax',
    'replicate',
    'azure_openai',
    'openrouter',
    'jimeng',
  ],
  video: ['custom'],
  audio: ['custom'],
};
const options = (values: string[]) =>
  values.map((value) => ({ value, label: value }));
const protocols = computed(() =>
  options(protocolNames[draft.value?.type ?? 'llm']),
);
const fields = computed(() =>
  Object.entries(labels)
    .filter(
      ([key]) =>
        key !== 'apiSecret' ||
        (draft.value?.type === 'image' && draft.value.protocol === 'jimeng'),
    )
    .map(([value, label]) => ({
      value,
      label,
      disabled: value === 'apiKey' || value === 'apiSecret',
    })),
);
const [Grid, gridApi] = useVbenVxeGrid<Provider>({
  formOptions: {
    submitOnEnter: true,
    showCollapseButton: false,
    schema: [
      {
        fieldName: 'keyword',
        label: '搜索厂商',
        component: 'Input',
        componentProps: { allowClear: true, placeholder: '厂商名称或标识' },
      },
      {
        fieldName: 'type',
        label: '模型类型',
        component: 'Select',
        componentProps: {
          allowClear: true,
          options: types,
          placeholder: '全部类型',
        },
      },
      {
        fieldName: 'protocol',
        label: '调用协议',
        component: 'Select',
        componentProps: {
          allowClear: true,
          options: options([...new Set(Object.values(protocolNames).flat())]),
          placeholder: '全部协议',
        },
      },
    ],
  },
  gridOptions: {
    height: 'auto',
    align: 'left',
    pagerConfig: { pageSize: 20 },
    toolbarConfig: { refresh: true, search: true },
    columns: [
      {
        field: 'label',
        title: '厂商名称',
        minWidth: 170,
        slots: { default: 'vendor' },
      },
      { field: 'key', title: '厂商标识', minWidth: 150 },
      {
        field: 'type',
        title: '模型类型',
        width: 100,
        formatter: ({ cellValue }: { cellValue: string }) =>
          types.find((t) => t.value === cellValue)?.label ?? cellValue,
      },
      {
        field: 'fields',
        title: '用户配置项',
        minWidth: 260,
        slots: { default: 'fields' },
      },
      {
        title: '操作',
        width: 86,
        fixed: 'right',
        slots: { default: 'action' },
      },
    ],
    proxyConfig: {
      ajax: {
        query: async (
          { page }: { page: { currentPage: number; pageSize: number } },
          filters: Record<string, string>,
        ) => {
          rows.value = await requestClient.get<Provider[]>('/ai/providers');
          loaded.value = true;
          const keyword = String(filters.keyword ?? '')
            .trim()
            .toLowerCase();
          const matches = rows.value.filter(
            (p) =>
              (!filters.type || filters.type === p.type) &&
              (!filters.protocol || filters.protocol === p.protocol) &&
              `${p.label} ${p.key}`.toLowerCase().includes(keyword),
          );
          return {
            items: matches.slice(
              (page.currentPage - 1) * page.pageSize,
              page.currentPage * page.pageSize,
            ),
            total: matches.length,
          };
        },
      },
    },
  },
});
function edit(row?: Provider) {
  original.value = row;
  draft.value = row
    ? { ...row, fields: [...row.fields] }
    : {
        type: 'llm',
        key: '',
        label: '',
        protocol: 'openai',
        apiFormat: 'openai',
        model: '',
        baseUrl: '',
        websiteUrl: '',
        icon: 'assets/images/model-provider-logos/PIPELLM.png',
        fields: ['name', 'baseUrl', 'apiKey', 'model'],
      };
  customList.value = !!row?.modelsUrl;
}
function protocolChanged() {
  const row = draft.value;
  if (!row) return;
  row.apiFormat = row.protocol === 'anthropic' ? 'anthropic' : 'openai';
  row.fields = row.fields.filter((f) => f !== 'apiSecret');
  if (row.type === 'image' && row.protocol === 'jimeng')
    row.fields.push('apiSecret');
}
function typeChanged() {
  const row = draft.value;
  if (!row) return;
  row.protocol = protocolNames[row.type][0]!;
  protocolChanged();
  row.modelsUrl = '';
  customList.value = false;
}
async function upload(event: Event) {
  const input = event.target as HTMLInputElement,
    file = input.files?.[0];
  input.value = '';
  if (!file || !draft.value || locked.value) return;
  if (
    !['image/png', 'image/jpeg', 'image/webp'].includes(file.type) ||
    file.size > 2 * 1024 * 1024
  ) {
    message.warning('请选择 2 MB 以内的 PNG、JPEG 或 WebP 图片');
    return;
  }
  uploading.value = true;
  try {
    const asset = await uploadAdminPlatformLogo(file);
    if (asset.publicUrl) draft.value.icon = asset.publicUrl;
    else message.error('未获取到图片地址，请重新上传');
  } finally {
    uploading.value = false;
  }
}
async function save() {
  const row = draft.value;
  if (!row || locked.value) return;
  row.label = row.label.trim();
  row.key = row.key.trim();
  if (!row.label || !/^[\w.-]{1,100}$/.test(row.key)) {
    message.warning('请输入厂商名称和有效标识');
    return;
  }
  const old = original.value;
  const index = old
    ? rows.value.findIndex((p) => p.type === old.type && p.key === old.key)
    : -1;
  if (old && index < 0) {
    message.warning('厂商已变更，请重新打开编辑');
    return;
  }
  if (
    rows.value.some(
      (p, i) => i !== index && p.type === row.type && p.key === row.key,
    )
  ) {
    message.warning('该类型中已有此厂商标识');
    return;
  }
  if (
    (['baseUrl', 'model'] as const).some(
      (f) =>
        !row.fields.includes(f) && (!row[f]?.trim() || row[f].includes('${')),
    )
  ) {
    message.warning('隐藏请求地址或模型名称前，请先填写可用默认值');
    return;
  }
  if (!customList.value) delete row.modelsUrl;
  if (customList.value && !row.modelsUrl?.trim()) {
    message.warning('请输入模型列表接口地址');
    return;
  }
  // A renamed preset still identifies the same saved profiles. A different type is a new binding.
  if (!old || old.type !== row.type)
    row.bindingKey = Array.from(
      crypto.getRandomValues(new Uint32Array(4)),
    ).join('-');
  else if (old.key !== row.key) row.bindingKey = old.bindingKey ?? old.key;
  const next = [...rows.value];
  next[index < 0 ? next.length : index] = row;
  saving.value = true;
  try {
    await requestClient.post('/ai/admin/providers', next);
    draft.value = undefined;
    message.success('厂商已保存');
    await gridApi.query();
  } finally {
    saving.value = false;
  }
}
</script>
<template>
  <div class="h-full">
    <Page auto-content-height title="模型厂商"
      ><Grid table-title="厂商列表">
        <template #toolbar-tools
          ><Button type="primary" :disabled="!loaded" @click="edit()"
            ><template #icon><Plus :size="16" /></template>新增厂商</Button
          ></template
        >
        <template #vendor="{ row }"
          ><div class="flex items-center gap-3">
            <img :src="logo(row.icon)" alt="" class="size-8 object-contain" />{{
              row.label
            }}
          </div></template
        >
        <template #fields="{ row }"
          ><Tag v-for="field in row.fields" :key="field">{{
            labels[field]
          }}</Tag></template
        >
        <template #action="{ row }"
          ><Button type="link" size="small" @click="edit(row)"
            ><template #icon><Pencil :size="14" /></template>编辑</Button
          ></template
        >
      </Grid></Page
    >
    <Drawer
      :open="!!draft"
      :title="original ? '编辑厂商' : '新增厂商'"
      width="min(640px, 100vw)"
      :closable="!locked"
      :mask-closable="!locked"
      @close="!locked && (draft = undefined)"
    >
      <template #extra
        ><div class="flex gap-2">
          <Button :disabled="locked" @click="draft = undefined">取消</Button
          ><Button
            type="primary"
            :loading="saving"
            :disabled="uploading"
            @click="save"
            >保存</Button
          >
        </div></template
      >
      <Form
        v-if="draft"
        layout="vertical"
        :disabled="locked"
        class="grid grid-cols-1 gap-x-5 sm:grid-cols-2"
      >
        <FormItem label="厂商 Logo" class="sm:col-span-2"
          ><button
            type="button"
            class="group relative block size-16 rounded-md border bg-background p-2"
            aria-label="上传厂商 Logo"
            :disabled="locked"
            @click="logoInput?.click()"
          >
            <img
              :src="logo(draft.icon)"
              class="size-full object-contain"
              alt=""
            /><span
              class="absolute inset-0 grid place-items-center rounded-md bg-black/45 text-white opacity-0 group-hover:opacity-100 group-focus-visible:opacity-100"
              ><Upload :size="20"
            /></span></button
          ><input
            ref="logoInput"
            type="file"
            hidden
            accept="image/png,image/jpeg,image/webp"
            @change="upload"
        /></FormItem>
        <FormItem label="厂商名称" required
          ><Input v-model:value="draft.label" /></FormItem
        ><FormItem label="厂商标识" required
          ><Input v-model:value="draft.key" :maxlength="100"
        /></FormItem>
        <FormItem label="模型类型" required
          ><Select
            v-model:value="draft.type"
            :options="types"
            @change="typeChanged" /></FormItem
        ><FormItem label="调用协议" required
          ><Select
            v-model:value="draft.protocol"
            :options="protocols"
            @change="protocolChanged"
        /></FormItem>
        <FormItem label="默认请求地址"
          ><Input v-model:value="draft.baseUrl" /></FormItem
        ><FormItem label="默认模型名称"
          ><Input v-model:value="draft.model"
        /></FormItem>
        <FormItem label="官网链接" class="sm:col-span-2"
          ><Input v-model:value="draft.websiteUrl"
        /></FormItem>
        <FormItem
          class="sm:col-span-2"
          v-if="draft.type === 'llm' || draft.type === 'image' || customList"
          ><Checkbox v-model:checked="customList">自定义模型列表接口</Checkbox
          ><Input
            v-if="customList"
            v-model:value="draft.modelsUrl"
            class="mt-2"
            aria-label="模型列表接口地址"
            placeholder="https://…/models"
        /></FormItem>
        <FormItem label="用户配置项" class="sm:col-span-2"
          ><CheckboxGroup v-model:value="draft.fields" :options="fields"
        /></FormItem>
      </Form>
    </Drawer>
  </div>
</template>
