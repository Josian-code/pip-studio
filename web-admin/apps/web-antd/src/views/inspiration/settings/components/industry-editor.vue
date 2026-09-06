<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { useVbenDrawer } from '@vben/common-ui';
import {
  Alert,
  Button,
  Form,
  FormItem,
  Input,
  InputNumber,
  Select,
  Switch,
  Table,
  message,
} from 'ant-design-vue';
import { FlaskConical } from 'lucide-vue-next';
import {
  previewAdminIndustry,
  saveAdminIndustry,
  type AdminIndustry,
  type AdminIndustryPreview,
} from '#/features/inspiration/api';
import {
  industryDraft,
  industryFormError,
  industryPayload,
} from '#/features/inspiration/model/industry-form';
import ConfigHelp from './config-help.vue';

const props = defineProps<{ open: boolean; row: AdminIndustry | null; testing: boolean }>();
const emit = defineEmits<{ 'update:open': [boolean]; saved: [] }>();
const draft = ref(industryDraft(null));
const saving = ref(false);
const error = ref('');
const title = ref('');
const summary = ref('');
const testing = ref(false);
const previewError = ref('');
const preview = ref<AdminIndustryPreview | null>(null);
let sequence = 0;
onBeforeUnmount(() => sequence++);
const [Drawer, drawerApi] = useVbenDrawer({
  class: 'w-full! sm:w-190! sm:max-w-full!',
  closeOnClickModal: true,
  closeOnPressEscape: true,
  destroyOnClose: true,
  footer: true,
  onBeforeClose: () => !saving.value,
  onOpenChange: (open) => emit('update:open', open),
});
watch(
  () => props.open,
  (open) => {
    sequence++;
    testing.value = false;
    preview.value = null;
    if (!open) {
      drawerApi.close();
      return;
    }
    draft.value = industryDraft(props.row);
    title.value = '';
    summary.value = '';
    error.value = '';
    previewError.value = '';
    drawerApi.setState({
      title: props.testing ? '试分类' : props.row ? `编辑${props.row.name}` : '新增行业',
    });
    drawerApi.open();
  },
  { immediate: true },
);
watch(
  [draft, title, summary],
  () => {
    sequence++;
    testing.value = false;
    preview.value = null;
    previewError.value = '';
  },
  { deep: true, flush: 'sync' },
);

async function save() {
  if (saving.value) return;
  error.value = industryFormError(draft.value);
  if (error.value) return;
  saving.value = true;
  try {
    await saveAdminIndustry(industryPayload(draft.value));
    message.success('行业已保存');
    emit('update:open', false);
    emit('saved');
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : '行业保存失败';
  } finally {
    saving.value = false;
  }
}
async function test() {
  if (testing.value) return;
  previewError.value = !title.value.trim()
    ? '请填写样例标题'
    : props.testing
      ? ''
      : industryFormError(draft.value);
  if (previewError.value) return;
  const request = ++sequence;
  testing.value = true;
  preview.value = null;
  try {
    const result = await previewAdminIndustry({
      title: title.value.trim(),
      summary: summary.value.trim(),
      ...(!props.testing ? { draft: industryPayload(draft.value) } : {}),
    });
    if (request === sequence) preview.value = result;
  } catch (reason) {
    if (request === sequence)
      previewError.value = reason instanceof Error ? reason.message : '试分类失败';
  } finally {
    if (request === sequence) testing.value = false;
  }
}
const wordFields = [
  {
    key: 'keywords' as const,
    label: '包含关键词',
    help: '标题或摘要命中任意关键词时参与分类。英文不区分大小写，按词边界匹配；中文按字面匹配。清空后不再通过关键词命中。',
  },
  {
    key: 'excludedKeywords' as const,
    label: '排除关键词',
    help: '标题或摘要命中任意排除词时，不归入本行业，优先于包含词。',
  },
  {
    key: 'ambiguousKeywords' as const,
    label: '歧义词',
    help: '先加入包含关键词。此类词不能独立触发分类，必须同时命中本行业的其他非歧义关键词。',
  },
];
const columns = [
  { title: '匹配行业', dataIndex: 'name', width: 130 },
  { title: '规则分', dataIndex: 'score', width: 85 },
  { title: '命中词', key: 'words' },
];
</script>

<template>
  <Drawer>
    <Alert v-if="error" :message="error" type="error" show-icon class="mb-4" />
    <Form v-if="!props.testing" layout="vertical" :disabled="saving" @finish="save">
      <section class="mb-6">
        <h3 class="mb-4 border-b pb-2 text-sm font-semibold">行业资料</h3>
        <FormItem label="行业名称" required
          ><Input v-model:value="draft.name" :maxlength="128" aria-label="行业名称"
        /></FormItem>
        <FormItem label="说明"
          ><Input.TextArea
            v-model:value="draft.description"
            :rows="2"
            :maxlength="1000"
            aria-label="行业说明"
        /></FormItem>
        <div class="grid grid-cols-1 gap-x-6 sm:grid-cols-2">
          <FormItem>
            <template #label
              >启用行业<ConfigHelp
                label="启用行业"
                text="停用后不再参与自动识别，也不在前台展示，但保留历史分类。兜底行业不能停用。"
            /></template>
            <Switch
              v-model:checked="draft.enabled"
              :disabled="saving || row?.fallback"
              aria-label="启用行业"
            />
          </FormItem>
          <FormItem>
            <template #label
              >前台显示<ConfigHelp
                label="前台显示"
                text="控制前台热榜行业筛选及内容标签是否显示。隐藏不影响识别或历史分类；停用后不显示。"
            /></template>
            <Switch v-model:checked="draft.visible" aria-label="前台显示" />
          </FormItem>
          <FormItem>
            <template #label
              >前台排序<ConfigHelp
                label="前台排序"
                text="数字越小，行业筛选中越靠前，不影响内容分类结果。"
            /></template>
            <InputNumber
              v-model:value="draft.sortOrder"
              class="w-full!"
              :min="0"
              :max="100000"
              :precision="0"
              aria-label="前台排序"
            />
          </FormItem>
          <FormItem>
            <template #label
              >同分优先级<ConfigHelp
                label="同分优先级"
                text="多个行业规则分相同时，数字越大的行业优先采用，不改变规则分或前台排序。"
            /></template>
            <InputNumber
              v-model:value="draft.matchPriority"
              class="w-full!"
              :min="0"
              :max="10000"
              :precision="0"
              aria-label="同分优先级"
            />
          </FormItem>
        </div>
      </section>
      <section class="mb-6">
        <h3 class="mb-4 border-b pb-2 text-sm font-semibold">识别词库</h3>
        <FormItem v-for="field in wordFields" :key="field.key">
          <template #label
            >{{ field.label }}<ConfigHelp :label="field.label" :text="field.help"
          /></template>
          <Select
            v-model:value="draft[field.key]"
            mode="tags"
            :open="false"
            :token-separators="[',', '，', '\n']"
            :aria-label="field.label"
            class="w-full [&_.ant-select-selector]:max-h-60 [&_.ant-select-selector]:overflow-y-auto"
          />
        </FormItem>
      </section>
    </Form>
    <section class="min-w-0">
      <h3 v-if="!props.testing" class="mb-4 border-b pb-2 text-sm font-semibold">
        样例试分类<ConfigHelp
          label="样例试分类"
          text="使用当前目录及本次未保存的词库草稿，不保存行业、不改写历史内容。规则分不是准确率。"
        />
      </h3>
      <Form layout="vertical" @finish="test">
        <FormItem label="样例标题" required
          ><Input v-model:value="title" :maxlength="500" aria-label="样例标题"
        /></FormItem>
        <FormItem label="样例摘要"
          ><Input.TextArea
            v-model:value="summary"
            :rows="3"
            :maxlength="5000"
            aria-label="样例摘要"
        /></FormItem>
        <Button :loading="testing" :disabled="saving" @click="test">
          <template #icon><FlaskConical :size="16" class="mr-1 inline-block" /></template>试分类
        </Button>
      </Form>
      <Alert v-if="previewError" :message="previewError" type="error" show-icon class="mt-4" />
      <div v-if="preview" class="mt-5 min-w-0">
        <p class="mb-3 text-sm font-medium">{{ preview.message }}</p>
        <Table
          :columns="columns"
          :data-source="preview.matches"
          row-key="name"
          :pagination="false"
          size="small"
          :scroll="{ x: 480 }"
        >
          <template #bodyCell="{ column, record }">
            <span v-if="column.key === 'words'" class="break-words">{{
              record.keywords.join('、') || '未命中关键词'
            }}</span>
          </template>
        </Table>
      </div>
    </section>
    <template #footer>
      <div class="flex w-full justify-end gap-2">
        <Button :disabled="saving" @click="drawerApi.close()">{{
          props.testing ? '关闭' : '取消'
        }}</Button>
        <Button v-if="!props.testing" type="primary" :loading="saving" @click="save">保存</Button>
      </div>
    </template>
  </Drawer>
</template>
