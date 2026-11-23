<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { AppButton, AppFormItem, AppInput, AppInputNumber, AppModal, AppSegmented, AppSelect } from "@/shared/ui";
import type { AccountCanvas, AccountContentDefaults, AccountProfileSnapshot } from "../api";
import { effectiveContentDefaults } from "../lib/contentDefaults";
import AccountCanvasEditor from "./AccountCanvasEditor.vue";
import AccountFieldLabel from "./AccountFieldLabel.vue";

const props = defineProps<{ value: AccountContentDefaults; snapshot: AccountProfileSnapshot; platformKey?: string; initialContentType?: "article" | "image"; disabled?: boolean }>();
const emit = defineEmits<{ "update:value": [value: AccountContentDefaults] }>();
type Module = keyof AccountContentDefaults;
type Field = { key: string; label: string; input: "number" | "text" | "boolean" | "canvas"; min?: number; max?: number };
const module = ref<Module>(props.initialContentType ?? "article");
const resetOpen = ref(false);
const wechat = computed(() => props.platformKey === "wechat_mp");
// 微信仅开放已有公众号与贴图号消费者。
const modules = computed(() => wechat.value ? [
  { value: "article", label: "公众号" }, { value: "image", label: "贴图号" },
] : [
  { value: "article", label: "图文" }, { value: "image", label: "图片" },
  { value: "video", label: "视频" }, { value: "audio", label: "音频" },
].filter((item) => props.snapshot.platformDeclaredContentTypes?.includes(item.value)));
watch(modules, (values) => {
  if (!values.some((item) => item.value === module.value)) {
    module.value = (values[0]?.value ?? "article") as Module;
    resetOpen.value = false;
  }
}, { immediate: true });
const definitions: Record<Module, Field[]> = {
  article: [
    { key: "targetWords", label: "文章篇幅（字）", input: "number", min: 1, max: 100000 },
    { key: "paragraphCount", label: "段落目标", input: "number", min: 0, max: 500 },
    { key: "imageCount", label: "正文配图数量", input: "number", min: 0, max: 20 },
  ],
  image: [
    { key: "canvas", label: "图片画布", input: "canvas" },
    { key: "imageCount", label: "生成张数", input: "number", min: 1, max: 20 },
  ],
  video: [
    { key: "canvas", label: "视频画幅", input: "canvas" },
    { key: "durationSeconds", label: "目标时长（秒）", input: "number", min: 1, max: 86400 },
    { key: "resolution", label: "分辨率", input: "text" },
    { key: "frameRate", label: "帧率", input: "number", min: 1, max: 240 },
    { key: "subtitles", label: "字幕", input: "boolean" },
  ],
  audio: [
    { key: "durationSeconds", label: "目标时长（秒）", input: "number", min: 1, max: 86400 },
    { key: "language", label: "语言", input: "text" },
    { key: "voice", label: "声音偏好", input: "text" },
    { key: "pace", label: "语速倍率", input: "number", min: 0.25, max: 4 },
  ],
};
const draftSnapshot = computed(() => ({ ...props.snapshot, schemaVersion: 3,
  profile: { ...props.snapshot.profile, contentDefaults: props.value } }));
const resolved = computed(() => effectiveContentDefaults(draftSnapshot.value));
const fields = computed(() => definitions[module.value]);
const ownFields = computed(() => props.value[module.value] as Record<string, unknown> | undefined);
const overrides = computed(() => definitions[module.value].filter((field) => ownFields.value?.[field.key] != null));
const description = computed(() => module.value === "article"
  ? "篇幅是创作目标。正文配图数量用于规划插图位置，0 表示不配图，实际图片在编辑器中生成。"
  : module.value === "image" ? `${wechat.value ? "以图片为主，搭配简短文案。" : ""}最终像素由所选模型支持的规格决定。`
  : `${module.value === "video" ? "视频" : "音频"}可保存创作偏好，成品制作尚未接入。`);
const subtitleOptions = [{ value: "yes", label: "需要字幕" }, { value: "no", label: "不需要字幕" }];
function valueFor(field: Field) {
  return (resolved.value[module.value] as Record<string, unknown> | undefined)?.[field.key];
}
function numberFor(field: Field) { const value = valueFor(field); return typeof value === "number" ? value : undefined; }
function canvasFor(field: Field) { return valueFor(field) as AccountCanvas | undefined; }
function update(field: Field, value: string | number | boolean | AccountCanvas | null | undefined) {
  const fields = { ...props.value[module.value] } as Record<string, unknown>;
  if (value == null || value === "") delete fields[field.key];
  else fields[field.key] = value;
  const next = { ...props.value };
  if (Object.keys(fields).length) Object.assign(next, { [module.value]: fields });
  else delete next[module.value];
  emit("update:value", next);
}
function resetModule() {
  const next = { ...props.value };
  delete next[module.value];
  emit("update:value", next);
  resetOpen.value = false;
}
</script>

<template>
  <div class="space-y-6">
    <AppSegmented v-if="modules.length" :value="module" :options="modules" aria-label="创作默认的内容形式" @update:value="module = $event as Module" />
    <p v-else class="text-[14px] leading-5 text-studio-secondary">平台尚未配置支持的内容形式</p>
    <section v-if="modules.length" class="space-y-5" aria-label="创作规格">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <h4 class="text-[16px] font-semibold leading-6"><AccountFieldLabel label="创作规格" :help="description" /></h4>
        <AppButton size="small" :disabled="disabled || !overrides.length" @click="resetOpen = true">恢复默认规格</AppButton>
      </div>
      <div class="grid items-start gap-x-6 gap-y-4 sm:grid-cols-2">
        <template v-for="field in fields" :key="field.key">
          <AccountCanvasEditor v-if="field.input === 'canvas'" :value="canvasFor(field)" :inherited="ownFields?.[field.key] == null" :disabled="disabled" :label="field.label"
            :class="{ 'sm:row-span-2': wechat && module === 'image' }"
            @update:value="update(field, $event)" />
          <AppFormItem v-else-if="field.key === 'paragraphCount'" :label="field.label">
            <div class="flex min-w-0 items-center gap-2">
              <AppSelect class="min-w-0 max-w-36 flex-1" :disabled="disabled" :value="value.article?.paragraphCount == null ? 'inherit' : value.article.paragraphCount === 0 ? 'auto' : 'fixed'"
                :options="[{ value: 'inherit', label: '平台默认' }, { value: 'auto', label: '自动分段' }, { value: 'fixed', label: '指定段数' }]"
                aria-label="段落安排" @update:value="!disabled && update(field, $event === 'inherit' ? null : $event === 'auto' ? 0 : Math.max(1, numberFor(field) ?? 1))" />
              <AppInputNumber v-if="Number(value.article?.paragraphCount) > 0" class="min-w-0 flex-1" :value="numberFor(field)" :min="1" :max="field.max" :precision="0" :disabled="disabled" :aria-label="field.label" @update:value="update(field, $event)" />
            </div>
          </AppFormItem>
          <AppFormItem v-else :label="field.label">
            <AppSelect v-if="field.input === 'boolean'" :value="valueFor(field) === false ? 'no' : 'yes'" :options="subtitleOptions"
              :disabled="disabled" :aria-label="field.label" @update:value="update(field, $event === 'yes')" />
            <AppInputNumber v-else-if="field.input === 'number'" :value="numberFor(field)" :min="field.min" :max="field.max"
              :precision="field.key === 'pace' ? 2 : 0" :step="field.key === 'pace' ? 0.05 : 1" :disabled="disabled" :aria-label="field.label"
              @update:value="update(field, $event)" />
            <AppInput v-else :value="String(valueFor(field) ?? '')" :maxlength="field.key === 'voice' ? 160 : 64"
              :disabled="disabled" :aria-label="field.label" @update:value="update(field, String($event ?? ''))" />
            <AppButton v-if="field.key !== 'paragraphCount' && ownFields?.[field.key] != null" type="link" :disabled="disabled" @click="update(field, null)">使用平台默认</AppButton>
          </AppFormItem>
        </template>
        <slot name="presentation" :content-type="module" />
      </div>
    </section>
    <slot v-if="modules.length" :content-type="module" />
    <AppModal :open="resetOpen" title="恢复默认规格" size="md" description="恢复当前内容形式的默认值，其他内容形式的设置保持不变。" @update:open="resetOpen = $event">
      <template #footer>
        <AppButton @click="resetOpen = false">取消</AppButton>
        <AppButton type="primary" :disabled="disabled" @click="resetModule">恢复默认</AppButton>
      </template>
    </AppModal>
  </div>
</template>
