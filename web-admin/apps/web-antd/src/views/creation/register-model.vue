<script setup lang="ts">
import { reactive, ref } from 'vue';
import { Button, Input, InputNumber, Modal } from 'ant-design-vue';
import { createManagedModelPolicy, type ManagedModelRole } from '#/features/ai/api/managed-model.api';

const props = defineProps<{ role: ManagedModelRole }>();
const emit = defineEmits<{ registered: [id: string] }>();
const open = ref(false), saving = ref(false);
const blank = () => ({ name: '', key: '', endpoint: '', model: '', notice: '', input: 32000, output: 4096,
  timeout: 120, inputPrice: '', outputPrice: '', maxPrice: '', imagePrice: '', sizes: '', responseModels: '' });
const draft = reactive(blank());
async function save() {
  if (saving.value) return;
  saving.value = true;
  try {
    const spec = { schemaVersion: 1 as const, model: draft.model.trim(), endpointRef: draft.endpoint.trim(),
      maxInputCharacters: draft.input, timeoutSeconds: draft.timeout, dataHandlingNotice: draft.notice.trim() };
    const base = { policyKey: draft.key.trim(), name: draft.name.trim() };
    const row = props.role === 'image' ? await createManagedModelPolicy({ ...base, role: 'image', spec: { ...spec,
      maxOutputTokens: null, imageSizes: draft.sizes.trim().split(/[\s,，]+/), imagePrice: { schemaVersion: 1, quotaUnitsPerImage: draft.imagePrice.trim() } } })
      : await createManagedModelPolicy({ ...base, role: props.role, spec: { ...spec, maxOutputTokens: draft.output, imageSizes: [], textPrice: {
        schemaVersion: 1, inputUnitsPerMillion: draft.inputPrice.trim(), cachedInputUnitsPerMillion: null,
        outputUnitsPerMillion: draft.outputPrice.trim(), maximumQuotaUnits: draft.maxPrice.trim(),
        responseModels: (draft.responseModels.trim() || spec.model).split(/[\s,，]+/), } } });
    open.value = false;
    emit('registered', row.id);
  } finally { saving.value = false; }
}
</script>
<template>
  <Button @click="Object.assign(draft, blank()); open = true">登记模型</Button>
  <Modal v-model:open="open" title="登记系统模型" :footer="null" :mask-closable="!saving" :closable="!saving">
    <form class="mt-4 grid grid-cols-2 gap-3" @submit.prevent="save">
      <label>显示名称<Input v-model:value="draft.name" required /></label>
      <label>策略标识<Input v-model:value="draft.key" required pattern="[a-z][a-z0-9_.\-]{0,95}" /></label>
      <label>部署端点标识<Input v-model:value="draft.endpoint" required /></label>
      <label>调用型号<Input v-model:value="draft.model" required /></label>
      <label>最大输入字符<InputNumber v-model:value="draft.input" class="w-full" :min="1" :max="200000" /></label>
      <label>超时（秒）<InputNumber v-model:value="draft.timeout" class="w-full" :min="1" :max="600" /></label>
      <template v-if="role === 'image'">
        <label>图片尺寸<Input v-model:value="draft.sizes" placeholder="1024x1024" required /></label>
        <label>单张图片额度<Input v-model:value="draft.imagePrice" required /></label>
      </template>
      <template v-else>
        <label>输入额度 / 百万 token<Input v-model:value="draft.inputPrice" required /></label>
        <label>输出额度 / 百万 token<Input v-model:value="draft.outputPrice" required /></label>
        <label>单步额度上限<Input v-model:value="draft.maxPrice" required /></label>
        <label>最大输出 token<InputNumber v-model:value="draft.output" class="w-full" :min="1" :max="131072" /></label>
        <label class="col-span-2">响应型号<Input v-model:value="draft.responseModels" :placeholder="draft.model" /></label>
      </template>
      <label class="col-span-2">数据处理说明<Input.TextArea v-model:value="draft.notice" required /></label>
      <div class="col-span-2 flex justify-end"><Button html-type="submit" type="primary" :loading="saving">登记</Button></div>
    </form>
  </Modal>
</template>
