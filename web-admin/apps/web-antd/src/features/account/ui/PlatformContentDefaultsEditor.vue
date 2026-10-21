<script setup lang="ts">
import type { AccountCanvas, AccountContentDefaults } from '../api/account-content-defaults.types';

import { Button, Checkbox, Input, InputNumber, Select, Tooltip } from 'ant-design-vue';
import { CircleHelp } from 'lucide-vue-next';

import AccountCanvasEditor from './AccountCanvasEditor.vue';
import { initializePlatformContentDefaults } from '../lib/platform-content-defaults';

const props = defineProps<{ value: AccountContentDefaults; types: string[]; disabled?: boolean }>();
const emit = defineEmits<{ 'update:value': [value: AccountContentDefaults]; 'update:types': [value: string[]] }>();
function toggle(type: string, checked: boolean) {
  const types = checked ? [...new Set([...props.types, type])] : props.types.filter((item) => item !== type);
  emit('update:types', types);
  emit('update:value', initializePlatformContentDefaults(types, props.value));
}
type Module = keyof AccountContentDefaults;
function update(module: Module, key: string, value: AccountCanvas | boolean | null | number | string | undefined) {
  const fields: Record<string, unknown> = { ...props.value[module] };
  if (value === null || value === undefined || value === '') delete fields[key];
  else fields[key] = value;
  const next = { ...props.value };
  if (Object.keys(fields).length) next[module] = fields;
  else delete next[module];
  emit('update:value', next);
}
function reset(module: Module) {
  emit('update:value', { ...props.value, ...initializePlatformContentDefaults([module]) });
}
const subtitles = [
  { value: '', label: '使用初始值（添加字幕）' },
  { value: 'yes', label: '建议添加字幕' },
  { value: 'no', label: '建议不添加字幕' },
];
</script>

<template>
  <div class="space-y-5">
    <div class="flex flex-wrap items-center gap-x-8 gap-y-3">
      <Checkbox :checked="types.includes('article')" :disabled="disabled" @change="toggle('article', $event.target.checked)">图文</Checkbox>
      <Checkbox :checked="types.includes('image')" :disabled="disabled" @change="toggle('image', $event.target.checked)">图片</Checkbox>
      <Checkbox :checked="types.includes('video')" :disabled="disabled" @change="toggle('video', $event.target.checked)">视频</Checkbox>
      <Checkbox :checked="types.includes('audio')" :disabled="disabled" @change="toggle('audio', $event.target.checked)">音频</Checkbox>
    </div>
    <section v-if="types.includes('article')" class="space-y-3 border-t border-border pt-4">
      <div class="flex items-center justify-between gap-3">
        <h4 class="m-0 flex items-center gap-2 text-sm font-medium">图文默认值</h4>
        <Button v-if="!disabled" size="small" type="text" @click="reset('article')">恢复初始值</Button>
      </div>
      <div class="grid items-start gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <label class="grid content-start gap-1 text-sm">目标字数
          <InputNumber class="w-full" :value="value.article?.targetWords ?? undefined" :disabled="disabled"
            :min="1" :max="100000" :precision="0" placeholder="留空使用初始值" @change="update('article', 'targetWords', typeof $event === 'number' ? $event : undefined)" />
        </label>
        <label class="grid content-start gap-1 text-sm">段落数量
          <InputNumber class="w-full" :value="value.article?.paragraphCount ?? undefined" :disabled="disabled"
            :min="1" :max="500" :precision="0" placeholder="留空使用初始值" @change="update('article', 'paragraphCount', typeof $event === 'number' ? $event : undefined)" />
        </label>
        <label class="grid content-start gap-1 text-sm"><span class="flex items-center gap-1">配图数量（张）<Tooltip title="用于配图规划；当前正文生成只采用目标字数和段落数量，不会因此自动生成配图。"><button type="button" aria-label="配图数量说明" class="inline-flex text-muted-foreground"><CircleHelp :size="14" /></button></Tooltip></span>
          <InputNumber class="w-full" :value="value.article?.imageCount ?? undefined" :disabled="disabled"
            :min="1" :max="20" :precision="0" placeholder="留空使用初始值" @change="update('article', 'imageCount', typeof $event === 'number' ? $event : undefined)" />
        </label>
      </div>
    </section>
    <section v-if="types.includes('image')" class="space-y-3 border-t border-border pt-4">
      <div class="flex items-center justify-between gap-3">
        <h4 class="m-0 flex items-center gap-2 text-sm font-medium">图片默认值</h4>
        <Button v-if="!disabled" size="small" type="text" @click="reset('image')">恢复初始值</Button>
      </div>
      <div class="grid items-start gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <AccountCanvasEditor :value="value.image?.canvas" :disabled="disabled" @update:value="update('image', 'canvas', $event)" />
        <label class="grid content-start gap-1 text-sm">生成张数
          <InputNumber class="w-full" :value="value.image?.imageCount ?? undefined" :disabled="disabled"
            :min="1" :max="20" :precision="0" placeholder="留空使用初始值" @change="update('image', 'imageCount', typeof $event === 'number' ? $event : undefined)" />
        </label>
      </div>
    </section>
    <section v-if="types.includes('video')" class="space-y-3 border-t border-border pt-4">
      <div class="flex items-center justify-between gap-3">
        <h4 class="m-0 flex items-center gap-2 text-sm font-medium">视频默认值<Tooltip title="时长、画布等为创作规格；当前视频生成尚未接入，保存后供后续生产使用。"><button type="button" aria-label="视频默认值说明" class="inline-flex text-muted-foreground"><CircleHelp :size="14" /></button></Tooltip></h4>
        <Button v-if="!disabled" size="small" type="text" @click="reset('video')">恢复初始值</Button>
      </div>
      <div class="grid items-start gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <AccountCanvasEditor :value="value.video?.canvas" :disabled="disabled" @update:value="update('video', 'canvas', $event)" />
        <label class="grid content-start gap-1 text-sm">时长（秒）
          <InputNumber class="w-full" :value="value.video?.durationSeconds ?? undefined" :disabled="disabled"
            :min="1" :max="86400" :precision="0" placeholder="留空使用初始值" @change="update('video', 'durationSeconds', typeof $event === 'number' ? $event : undefined)" />
        </label>
        <label class="grid content-start gap-1 text-sm">分辨率
          <Input :value="value.video?.resolution || ''" :disabled="disabled" :maxlength="64"
            placeholder="例如 1080p" @update:value="update('video', 'resolution', $event)" />
        </label>
        <label class="grid content-start gap-1 text-sm">帧率（帧/秒）
          <InputNumber class="w-full" :value="value.video?.frameRate ?? undefined" :disabled="disabled"
            :min="1" :max="240" :precision="0" placeholder="留空使用初始值" @change="update('video', 'frameRate', typeof $event === 'number' ? $event : undefined)" />
        </label>
        <label class="grid content-start gap-1 text-sm">字幕
          <Select :value="value.video?.subtitles == null ? '' : value.video.subtitles ? 'yes' : 'no'"
            :disabled="disabled" :options="subtitles"
            @change="update('video', 'subtitles', $event === '' ? undefined : $event === 'yes')" />
        </label>
      </div>
    </section>
    <section v-if="types.includes('audio')" class="space-y-3 border-t border-border pt-4">
      <div class="flex items-center justify-between gap-3">
        <h4 class="m-0 flex items-center gap-2 text-sm font-medium">音频默认值<Tooltip title="时长、语言和声音为通用创作偏好；当前音频生成尚未接入，不填写模型专属音色 ID。"><button type="button" aria-label="音频默认值说明" class="inline-flex text-muted-foreground"><CircleHelp :size="14" /></button></Tooltip></h4>
        <Button v-if="!disabled" size="small" type="text" @click="reset('audio')">恢复初始值</Button>
      </div>
      <div class="grid items-start gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <label class="grid content-start gap-1 text-sm">时长（秒）
          <InputNumber class="w-full" :value="value.audio?.durationSeconds ?? undefined" :disabled="disabled"
            :min="1" :max="86400" :precision="0" placeholder="留空使用初始值" @change="update('audio', 'durationSeconds', typeof $event === 'number' ? $event : undefined)" />
        </label>
        <label class="grid content-start gap-1 text-sm">语言
          <Input :value="value.audio?.language || ''" :disabled="disabled" :maxlength="64"
            placeholder="例如 zh-CN" @update:value="update('audio', 'language', $event)" />
        </label>
        <label class="grid content-start gap-1 text-sm">声音偏好
          <Input :value="value.audio?.voice || ''" :disabled="disabled" :maxlength="160"
            @update:value="update('audio', 'voice', $event)" />
        </label>
        <label class="grid content-start gap-1 text-sm">语速倍率
          <InputNumber class="w-full" :value="value.audio?.pace ?? undefined" :disabled="disabled"
            :min="0.25" :max="4" :step="0.05" placeholder="留空使用初始值" @change="update('audio', 'pace', typeof $event === 'number' ? $event : undefined)" />
        </label>
      </div>
    </section>
  </div>
</template>
<style scoped>
:deep(.ant-input-number) { width: 100%; }
</style>
