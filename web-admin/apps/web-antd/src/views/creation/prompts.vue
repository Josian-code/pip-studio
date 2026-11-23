<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { Page } from '@vben/common-ui';
import { Button, Empty, Modal, Spin, Textarea, message } from 'ant-design-vue';
import { ChevronRight } from 'lucide-vue-next';
import { promptScenes } from '#/features/ai/api/prompt-scenes';
import { requestClient } from '#/api/request';

interface Prompt {
  key: string;
  label: string;
  scene: string;
  usage: string;
  text: string;
  original: string;
}
const rows = ref<Prompt[]>([]),
  current = ref<Prompt>(),
  draft = ref(''),
  loading = ref(false),
  failed = ref(false),
  saving = ref(false);
const groups = computed(() => {
  const result = new Map<string, Prompt[]>();
  for (const row of rows.value) {
    if (!result.has(row.scene)) result.set(row.scene, []);
    result.get(row.scene)!.push(row);
  }
  return [...result.entries()];
});
async function load() {
  loading.value = true;
  failed.value = false;
  try {
    const list =
      await requestClient.get<Omit<Prompt, 'scene' | 'usage'>[]>(
        '/ai/admin/prompts',
      );
    const byKey = new Map(list.map((row) => [row.key, row]));
    rows.value = [
      ...new Set([...Object.keys(promptScenes), ...byKey.keys()]),
    ].flatMap((key) => {
      const row = byKey.get(key);
      return row
        ? [
            {
              ...row,
              ...(promptScenes[key] ?? { scene: '其他场景', usage: '' }),
            },
          ]
        : [];
    });
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}
function open(row: Prompt) {
  current.value = row;
  draft.value = row.text;
}
function close() {
  if (saving.value) return;
  if (draft.value === current.value?.text) {
    current.value = undefined;
    return;
  }
  Modal.confirm({
    title: '放弃未保存的修改？',
    okText: '放弃修改',
    cancelText: '继续编辑',
    onOk: () => {
      current.value = undefined;
    },
  });
}
async function save() {
  const row = current.value;
  if (!row || saving.value || !draft.value.trim()) return;
  saving.value = true;
  try {
    await requestClient.post('/ai/admin/prompts', {
      key: row.key,
      text: draft.value === row.original ? '' : draft.value,
    });
    row.text = draft.value;
    current.value = undefined;
    message.success('提示词已保存');
  } finally {
    saving.value = false;
  }
}
onMounted(load);
</script>
<template>
  <Page title="系统提示词">
    <Spin :spinning="loading"
      ><div v-if="failed" class="flex justify-center p-6">
        <Button @click="load">重新加载提示词</Button>
      </div>
      <Empty
        v-else-if="!loading && !rows.length"
        description="暂无系统提示词" />
      <section
        v-for="[scene, prompts] in groups"
        :key="scene"
        class="mb-5 rounded-lg bg-background p-5"
      >
        <h2 class="mb-3 text-base font-semibold">{{ scene }}</h2>
        <div class="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
          <button
            v-for="row in prompts"
            :key="row.key"
            type="button"
            class="flex items-center justify-between gap-3 rounded-md border border-border bg-background px-4 py-3 text-left hover:border-primary focus-visible:outline-primary"
            @click="open(row)"
          >
            <span
              ><strong class="block font-medium">{{ row.label }}</strong
              ><span class="mt-1 block text-sm text-muted-foreground">{{
                row.usage
              }}</span></span
            ><ChevronRight :size="16" class="shrink-0 text-muted-foreground" />
          </button>
        </div></section
    ></Spin>
    <Modal
      :open="!!current"
      :title="`${current?.scene} · ${current?.label}`"
      :width="840"
      :closable="!saving"
      :mask-closable="false"
      @cancel="close"
    >
      <template v-if="current"
        ><p class="mb-3 text-muted-foreground">{{ current.usage }}</p>
        <Textarea
          v-model:value="draft"
          aria-label="完整系统提示词"
          :auto-size="{ minRows: 5, maxRows: 18 }"
          :maxlength="64000"
          :disabled="saving"
      /></template>
      <template #footer
        ><div class="flex justify-between gap-3">
          <Button
            :disabled="saving || draft === current?.original"
            @click="draft = current?.original ?? ''"
            >恢复默认提示词</Button
          >
          <div class="flex gap-2">
            <Button :disabled="saving" @click="close">取消</Button
            ><Button
              type="primary"
              :loading="saving"
              :disabled="!draft.trim() || draft === current?.text"
              @click="save"
              >保存</Button
            >
          </div>
        </div></template
      >
    </Modal>
  </Page>
</template>
