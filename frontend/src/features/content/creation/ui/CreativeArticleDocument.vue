<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, provide, ref, shallowRef, watch } from "vue";
import { Crop, ImagePlus, Trash2, WandSparkles } from "lucide-vue-next";
import { AppAlert, AppButton, AppInput, AppTextarea, AppModal, AppTooltip } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import { NeutralRichTextEditor, previewNeutralMarkdownConversion } from "@/features/content/rich-editor";
import type { NeutralTextSelection } from "@/features/content/rich-editor";
import { getTemplateLibrary, getTemplateAssetPack, ImmutableImagePicker, ImmutableImagePreview,
  useImmutableImageUrls, uploadImmutableImage, recoverImmutableImage } from "@/features/material";
import type { ImmutableImage } from "@/features/material";
import type { CreativeBriefPreview } from "../api/creative-brief.api";
import CreativeInputSummary from "./CreativeInputSummary.vue";
import type { ContentDocument, ContentMediaRef } from "../api/content-revision.api";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import type { CreativeArticleWorkbenchActions } from "../model/creative-article-workbench";
import { workbenchImageTarget, workbenchTextSelection } from "../model/creative-article-workbench";
import { readWorkbenchDocument, renderWorkbenchDocument } from "../lib/workbench-document-bridge";
import { creativeDocumentKey } from "../lib/creative-document";
import WriterWorkbenchRouteView from "../wechat-article/ui/WriterWorkbenchRouteView.vue";
import { writerWorkbenchHostKey, type WriterWorkbenchDraft, type WriterWorkbenchHost } from "../wechat-article/engine/runtime/writerWorkbenchHost";

const props = withDefaults(defineProps<{
  document: Extract<ContentDocument, { schemaVersion: 1 | 2 | 3 }>;
  workspaceId: string;
  brief?: CreativeBriefPreview;
  accountName?: string | undefined;
  platformKey?: string | undefined;
  readOnly: boolean;
  saving: boolean;
  saveDisabled?: boolean;
  canConvert?: boolean;
  conversionKey?: string;
  itemId?: string;
  contentPlan?: Record<string, unknown> | null;
  active?: boolean;
  status?: string;
  message?: string;
  quality?: Record<string, unknown> | null;
  qualityChecking?: boolean;
  humanizing?: boolean;
  actions?: CreativeArticleWorkbenchActions;
}>(), { saveDisabled: false, canConvert: false, conversionKey: "", itemId: "", contentPlan: null,
  active: false, status: "draft", message: "" });
const emit = defineEmits<{
  change: [document: ContentDocument]; save: [];
  convert: [document: Extract<ContentDocument, { schemaVersion: 2 | 3 }>];
  editSelection: [selection: NeutralTextSelection, instruction?: string];
  editImage: [target: ImageEditTarget]; cropImage: [target: ImageEditTarget];
  interactionChange: [interacting: boolean];
}>();
const workbench = ref<InstanceType<typeof WriterWorkbenchRouteView> | null>(null);
const resources = useImmutableImageUrls();
const imageUrls = new Map<string, string>();
const availableMedia = new Map<string, ContentMediaRef>();
const leases = new Map<string, ReturnType<typeof resources.acquire>>();
const ready = ref(false);
const documentError = ref("");
const projectedHtml = ref("");
const revision = ref(0);
const localDraft = shallowRef<WriterWorkbenchDraft | null>(null);
let projectedSource: ContentDocument | null = null;
let latestProjection = 0;
let disposed = false;

async function retainImage(media: ContentMediaRef) {
  availableMedia.set(media.assetId, media);
  let lease = leases.get(media.assetId);
  if (!lease) {
    lease = resources.acquire({ ...media.image, workspaceId: props.workspaceId, assetId: media.assetId });
    leases.set(media.assetId, lease);
  }
  try { imageUrls.set(media.assetId, await lease.url); }
  catch (error) { lease.release(); leases.delete(media.assetId); throw error; }
}
watch(() => [props.document, props.workspaceId] as const, async ([value], _, onCleanup) => {
  const ticket = ++latestProjection;
  let current = true;
  onCleanup(() => { current = false; });
  if (value.schemaVersion === 1) { ready.value = false; return; }
  try {
    await Promise.all(value.media.map(retainImage));
    if (!current || disposed || ticket !== latestProjection) return;
    const html = renderWorkbenchDocument(value, imageUrls);
    let echoed = false;
    if (localDraft.value && value.title === localDraft.value.title) {
      try { echoed = creativeDocumentKey(readWorkbenchDocument(localDraft.value.html, value, imageUrls,
        [...availableMedia.values()])) === creativeDocumentKey(value); }
      catch { /* 外部版本可替换已拒绝的本地格式，不用旧稿阻止读取新版本。 */ }
    }
    if (!echoed) {
      projectedSource = value;
      projectedHtml.value = html;
      revision.value++;
    }
    documentError.value = "";
    ready.value = true;
  } catch (error) {
    if (current) documentError.value = error instanceof Error ? error.message : "原稿读取失败，请保留原文。";
  }
}, { immediate: true });

function changed(draft: WriterWorkbenchDraft) {
  if (props.readOnly || props.document.schemaVersion === 1) return false;
  // 原图文直接读回时保留服务器原始节点，HTML 往返会补空属性，不能因此触发保存。
  if (props.document === projectedSource && draft.html === projectedHtml.value && draft.title === props.document.title) {
    documentError.value = "";
    localDraft.value = draft;
    return true;
  }
  localDraft.value = draft;
  try {
    const value = readWorkbenchDocument(draft.html, props.document, imageUrls, [...availableMedia.values()]);
    value.title = draft.title;
    documentError.value = "";
    if (creativeDocumentKey(value) !== creativeDocumentKey(props.document)) emit("change", value);
    return true;
  } catch (error) {
    documentError.value = error instanceof Error ? error.message : "正文暂时无法保存，编辑内容已保留。";
    return false;
  }
}
function flush() {
  if (props.readOnly || props.document.schemaVersion === 1) return true;
  const draft = workbench.value?.readDraft();
  return draft ? changed(draft) : !documentError.value;
}
const deliveryOpen = ref(false);
const deliveryBusy = ref(false);
async function openDelivery() {
  if (props.readOnly || props.saving || !flush()) return;
  await nextTick();
  deliveryOpen.value = true;
}
async function continueDelivery() {
  if (deliveryBusy.value || props.readOnly || props.saving) return;
  deliveryBusy.value = true;
  try {
    const actions = await prepareAction();
    deliveryOpen.value = false;
    await actions.publish();
  } catch (error) {
    appMessage.error(error instanceof Error ? error.message : "请保存正文后再继续。");
  } finally { deliveryBusy.value = false; }
}
defineExpose({ flush, openDelivery });
async function save(draft: WriterWorkbenchDraft) {
  if (!changed(draft)) return false;
  await nextTick();
  if (props.actions) return props.actions.save();
  emit("save");
  return false;
}
function requireActions() {
  if (!props.actions || props.readOnly) throw new Error("请返回可编辑的工作稿后操作。");
  return props.actions;
}
async function prepareAction() {
  if (!flush()) throw new Error(documentError.value);
  await nextTick();
  const actions = requireActions();
  if (!(await actions.save())) throw new Error("请先处理正文保存结果，再继续操作。");
  return actions;
}
const pickerOpen = ref(false);
let pickerSource = "";
async function chooseCover() {
  if (props.readOnly || props.saving || props.document.schemaVersion !== 3 || !flush()) return;
  await nextTick();
  pickerSource = creativeDocumentKey(props.document);
  pickerOpen.value = true;
}
function mediaForImage(image: ImmutableImage, role: "inline" | "cover"): ContentMediaRef {
  const { schemaVersion, contentType, sizeBytes, width, height, checksum } = image;
  return { assetId: image.assetId, role, image: { schemaVersion, contentType, sizeBytes, width, height, checksum } };
}
async function selectedImage(image: ImmutableImage) {
  if (image.workspaceId !== props.workspaceId || props.readOnly || props.saving || !pickerOpen.value
      || props.document.schemaVersion !== 3 || pickerSource !== creativeDocumentKey(props.document)) return;
  try {
    const media = mediaForImage(image, "cover");
    await retainImage(media);
    if (disposed || props.readOnly || pickerSource !== creativeDocumentKey(props.document)) return;
    emit("change", { ...props.document, media: [...props.document.media.filter((item) => item.role !== "cover"), media] });
    pickerOpen.value = false;
  } catch (error) { appMessage.error(error instanceof Error ? error.message : "图片读取失败"); }
}
watch(pickerOpen, (open) => emit("interactionChange", open));
const cover = computed(() => props.document.media.find((image) => image.role === "cover"));
const coverImage = computed(() => cover.value ? { ...cover.value.image,
  workspaceId: props.workspaceId, assetId: cover.value.assetId } : null);
async function changeCover(action: "generate" | "remove" | "crop") {
  if (props.readOnly || props.saving || props.document.schemaVersion !== 3 || !flush()) return;
  await nextTick();
  if (action === "remove") emit("change", { ...props.document,
    media: props.document.media.filter((image) => image.role !== "cover") });
  else if (action === "crop" && cover.value) {
    deliveryOpen.value = false;
    emit("cropImage", { operation: "crop", role: "cover", sourceAssetId: cover.value.assetId });
  } else if (action === "generate") {
    deliveryOpen.value = false;
    emit("editImage", { operation: "setCover", role: "cover",
    ...(cover.value ? { sourceAssetId: cover.value.assetId } : {}) });
  }
}
const pendingUpload = new WeakMap<File, string>();

const host: WriterWorkbenchHost = {
  document: computed(() => ({ itemId: props.itemId, title: props.document.title, html: projectedHtml.value,
    revision: String(revision.value), contentPlan: props.contentPlan, active: props.active,
    status: props.status, message: props.message, quality: props.quality ?? null,
    qualityChecking: Boolean(props.qualityChecking), humanizing: Boolean(props.humanizing) })),
  readOnly: computed(() => props.readOnly || !ready.value),
  saving: computed(() => props.saving), dirty: computed(() => !props.saveDisabled), changed, save,
  loadTemplates: () => getTemplateLibrary(props.workspaceId),
  loadTemplatePack: (key) => getTemplateAssetPack(key, props.workspaceId),
  generate: async () => (await prepareAction()).generate(),
  cancelGeneration: () => requireActions().cancelGeneration(),
  back: () => requireActions().back(),
  publish: async () => (await prepareAction()).publish(),
  checkQuality: async (options) => (await prepareAction()).checkQuality(options),
  humanize: async (options) => (await prepareAction()).humanize(options),
  cancelReview: () => requireActions().cancelReview(),
  assist: async (request) => {
    if (request.destination === "assistant") {
      const base = props.conversionKey;
      if (request.operation !== "rewrite" || !flush()) throw new Error("请先保存原稿，再选中要改写的文字。");
      await nextTick();
      if (disposed || base !== props.conversionKey || props.saving || props.readOnly || workbench.value?.readDraft().html !== request.html)
        throw new Error("原稿已变化，请在最新工作稿中重新选择。");
      const selection = workbenchTextSelection(props.document, request.html, request.blockIndex,
        request.selectionStart, request.selectionEnd);
      if (!selection || selection.selectedText !== request.selectedText)
        throw new Error("请在已保存的同一段正文内重新选择文字。");
      return requireActions().handoffSelection(selection, request.instruction) ? null : false;
    }
    const actions = await prepareAction();
    const selection = workbenchTextSelection(props.document, request.html, request.blockIndex,
      request.operation === "insert" ? request.selectionEnd : request.selectionStart,
      request.selectionEnd, request.operation === "insert");
    if (!selection) throw new Error("请在同一正文段落内选择文字，标题、表格或跨段范围需要分别修改。");
    await actions.editSelection(selection, request.instruction, request.operation === "insert" ? "insertAfter" : "replace");
    return null;
  },
  generateImage: async (request) => {
    const actions = await prepareAction();
    await actions.editImage(workbenchImageTarget(props.document, imageUrls, request), request.prompt);
    return null;
  },
  uploadImage: async (file) => {
    if (props.readOnly || props.saving || props.document.schemaVersion !== 3) throw new Error("请先启用图片编辑。");
    let image: ImmutableImage;
    const pending = pendingUpload.get(file);
    if (pending) image = await recoverImmutableImage({ workspaceId: props.workspaceId, requestId: pending });
    else {
      const requestId = crypto.randomUUID();
      pendingUpload.set(file, requestId);
      image = await uploadImmutableImage(props.workspaceId, requestId, file);
    }
    if (disposed || image.workspaceId !== props.workspaceId) return null;
    await retainImage(mediaForImage(image, "inline"));
    pendingUpload.delete(file);
    return { url: imageUrls.get(image.assetId)!, fileName: image.fileName };
  },
};
provide(writerWorkbenchHostKey, host);

const conversionOpen = ref(false);
const conversion = ref<Extract<ContentDocument, { schemaVersion: 3 }> | null>(null);
let conversionSource = "";
function previewConversion() {
  if (props.readOnly || props.saving || !props.canConvert || props.document.schemaVersion === 3) return;
  conversion.value = { ...props.document, schemaVersion: 3, markdown: "", richText: props.document.schemaVersion === 1
    ? previewNeutralMarkdownConversion(props.document.markdown) : props.document.richText };
  conversionSource = creativeDocumentKey(props.document);
  conversionOpen.value = true;
}
function confirmConversion() {
  if (!conversion.value || conversionSource !== creativeDocumentKey(props.document) || !props.canConvert) return;
  emit("convert", conversion.value);
  conversionOpen.value = false;
}
onBeforeUnmount(() => { disposed = true; emit("interactionChange", false); });
</script>

<template>
  <section class="creative-document">
    <AppAlert v-if="documentError && !ready" type="warning" :message="documentError" />
    <template v-if="document.schemaVersion === 1">
      <AppInput :value="document.title" :readonly="readOnly || saving" aria-label="作品标题"
        @update:value="emit('change', { ...document, title: $event })" />
      <AppTextarea :value="document.markdown" :readonly="readOnly || saving" :rows="24" aria-label="Markdown 正文"
        @update:value="emit('change', { ...document, markdown: $event })" />
      <AppButton v-if="!readOnly" :disabled="!canConvert || saving" @click="previewConversion">转换为富文本</AppButton>
    </template>
    <WriterWorkbenchRouteView v-else-if="ready" ref="workbench" :show-composer-fallback="false">
      <template #status>
        <AppTooltip v-if="documentError" :title="documentError" as-child>
          <span tabindex="0" role="status" class="shrink-0 text-sm text-amber-800" :aria-label="documentError">无法保存</span>
        </AppTooltip>
      </template>
      <template #actions>
        <slot name="actions" />
        <AppButton v-if="readOnly && cover" @click="deliveryOpen = true">查看封面</AppButton>
      </template>
      <template #conditions>
        <CreativeInputSummary v-if="brief" compact :value="brief" :account-name="accountName" :platform-key="platformKey" />
        <p v-else>本篇未记录创作条件。</p>
      </template>
    </WriterWorkbenchRouteView>
    <p v-else-if="!documentError" role="status">正在读取原稿和图片…</p>
    <AppButton v-if="document.schemaVersion === 2 && !readOnly" :disabled="!canConvert || saving"
      @click="previewConversion">启用图片编辑</AppButton>
    <AppModal v-model:open="deliveryOpen" title="封面与发送" size="lg">
    <section v-if="document.schemaVersion === 3" class="creative-cover-preparation">
      <div class="creative-row">
        <h2>作品封面</h2>
        <template v-if="!readOnly">
          <AppButton :icon="WandSparkles" :disabled="saving" @click="changeCover('generate')">AI 创作封面</AppButton>
          <AppButton :icon="ImagePlus" :disabled="saving" @click="chooseCover">{{ cover ? '更换封面' : '选择封面' }}</AppButton>
          <AppButton v-if="cover" :icon="Trash2" :disabled="saving" @click="changeCover('remove')">移除封面</AppButton>
          <AppButton v-if="cover" :icon="Crop" :disabled="saving" @click="changeCover('crop')">裁切封面</AppButton>
        </template>
      </div>
      <ImmutableImagePreview v-if="coverImage" :image="coverImage" alt="作品封面" />
      <p v-else class="creative-cover-empty">尚未选择封面，可在此选择素材或使用 AI 创作。</p>
    </section>
    <p v-else>继续后核对平台所需的封面和发送资料。</p>
    <template #footer>
      <AppButton @click="deliveryOpen = false">{{ readOnly ? "关闭" : "返回编辑" }}</AppButton>
      <AppButton v-if="!readOnly" type="primary" :loading="deliveryBusy" :disabled="readOnly || saving || !actions" @click="continueDelivery">下一步：平台发送</AppButton>
    </template>
    </AppModal>
    <ImmutableImagePicker v-model:open="pickerOpen" :workspace-id="workspaceId" :disabled="readOnly || saving" @select="selectedImage" />
    <AppModal v-model:open="conversionOpen" title="检查转换后的正文" size="xl">
      <p>确认后新建工作稿，原稿保留在历史版本中。</p>
      <NeutralRichTextEditor v-if="conversion" :model-value="conversion.richText" read-only />
      <template #footer>
        <AppButton @click="conversionOpen = false">保留原文</AppButton>
        <AppButton :disabled="readOnly || saving || !canConvert" @click="confirmConversion">确认转换</AppButton>
      </template>
    </AppModal>
  </section>
</template>
