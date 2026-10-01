<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { refDebounced, useEventListener } from "@vueuse/core";
import { Crop, Download, Save, FileType2, FileCode2, ImagePlus, Trash2, WandSparkles } from "lucide-vue-next";
import {
  ToolbarButton,
  NeutralRichTextEditor,
  previewNeutralMarkdownConversion,
  neutralRichTextHtml,
  neutralImageIds,
} from "@/features/content/rich-editor";
import type { NeutralTextSelection } from "@/features/content/rich-editor";
import { ImmutableImagePicker, ImmutableImagePreview, useImmutableImageUrls } from "@/features/material";
import type { ImmutableImage } from "@/features/material";
import { AppButton, AppInput, AppTextarea, AppTooltip, AppModal, AppSelect } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import type { RichTextDocument, RichTextNode } from "@/entities/content";
import type { ContentDocument, ContentImageEvidence, ContentMediaRef } from "../api/content-revision.api";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import { CREATIVE_PREVIEW_LIMIT, creativeArticlePreview } from "../lib/creative-article-preview";
import { creativeDocumentKey } from "../lib/creative-document";

const props = withDefaults(
  defineProps<{
    document: Extract<ContentDocument, { schemaVersion: 1 | 2 | 3 }>;
    workspaceId: string;
    readOnly: boolean;
    saving: boolean;
    saveDisabled?: boolean;
    canConvert?: boolean;
    canEditSelection?: boolean;
    conversionKey?: string;
  }>(),
  { canConvert: false, canEditSelection: false, conversionKey: "", saveDisabled: false }
);
const emit = defineEmits<{
  change: [value: ContentDocument];
  save: [];
  convert: [value: Extract<ContentDocument, { schemaVersion: 2 | 3 }>];
  editSelection: [value: NeutralTextSelection];
  editImage: [target: ImageEditTarget];
  cropImage: [target: ImageEditTarget];
  interactionChange: [value: boolean];
}>();
const preview = ref(false);
const conversionOpen = ref(false);
const conversion = ref<Extract<ContentDocument, { schemaVersion: 3 }> | null>(null);
const richEditor = ref<InstanceType<typeof NeutralRichTextEditor> | null>(null);
const pickerOpen = ref(false);
const composing = ref(false);
const toolbarDialogOpen = ref(false);
const pickerRole = ref<"inline" | "cover">("inline");
const resources = useImmutableImageUrls();
const evidenceById = new Map<string, ContentImageEvidence>();
const cover = computed(() => props.document.media.find((media) => media.role === "cover"));
const insertAfter = ref("-1");
const insertOptions = computed(() => [
  { label: "正文开头", value: "-1" },
  ...(props.document.schemaVersion === 1 ? [] : props.document.richText.content.map((_, index) => (
    { label: `第 ${index + 1} 个正文块后`, value: String(index) }
  ))),
]);
const inlinePositions = computed(() => {
  if (props.document.schemaVersion !== 3) return [];
  const positions: { path: number[]; assetId: string }[] = [];
  const visit = (nodes: RichTextNode[], path: number[]) => nodes.forEach((node, index) => {
    const next = [...path, index];
    if (node.type === "image" && typeof node.attrs?.["assetId"] === "string")
      positions.push({ path: next, assetId: node.attrs["assetId"] });
    if (node.content) visit(node.content, next);
  });
  visit(props.document.richText.content, []);
  return positions;
});
const coverImage = computed(() =>
  cover.value ? { ...cover.value.image, workspaceId: props.workspaceId, assetId: cover.value.assetId } : null
);
/** 正文清单上限对应服务端，不含重复出现次数；中立封面占一项。 */
const MEDIA_LIMIT = 20;
let pickerSource = "";
let pickerIdentity = "";
let conversionSource = "";
let conversionIdentity = "";
const markdown = computed(() => props.document.markdown);
const deferredMarkdown = refDebounced(markdown, 250);
const safePreview = computed(() => (preview.value ? creativeArticlePreview(deferredMarkdown.value) : ""));
watch(
  () => composing.value || pickerOpen.value || conversionOpen.value || toolbarDialogOpen.value,
  (value) => emit("interactionChange", value),
  { flush: "sync" }
);
useEventListener(window, "blur", () => {
  composing.value = false;
});
onBeforeUnmount(() => emit("interactionChange", false));

watch(
  () => props.document.media,
  (media) => {
    // 保留本工作行移除过的图片证据供撤销恢复；宿主换行/换空间时整组件卸载。
    for (const item of media) evidenceById.set(item.assetId, item.image);
  },
  { immediate: true, flush: "sync" }
);
function resolveImage(assetId: string) {
  const image = evidenceById.get(assetId);
  if (!image) throw new Error("原图片证据缺失，请保留原稿。");
  const reference = { ...image, workspaceId: props.workspaceId, assetId };
  return { width: image.width, height: image.height, acquire: () => resources.acquire(reference) };
}
function validateImages(ids: string[]) {
  return ids.length + (cover.value ? 1 : 0) <= MEDIA_LIMIT && ids.every((id) => evidenceById.has(id));
}
function mediaFor(value: RichTextDocument): ContentMediaRef[] {
  const result: ContentMediaRef[] = neutralImageIds(value).map((assetId) => {
    const image = evidenceById.get(assetId);
    if (!image) throw new Error("原图片证据缺失，请保留原稿。");
    return { assetId, image, role: "inline" };
  });
  if (cover.value) result.push(cover.value);
  return result;
}
function chooseImage(role: "inline" | "cover") {
  if (props.readOnly || props.saving || props.document.schemaVersion !== 3) return;
  pickerRole.value = role;
  pickerSource = creativeDocumentKey(props.document);
  // 工作行/空间切换由宿主 key 重建；同一稿保存后仅 CAS 前进，不使插入选区失效。
  pickerIdentity = props.workspaceId;
  pickerOpen.value = true;
}
function selectImage(image: ImmutableImage, alt: string) {
  if (
    props.readOnly ||
    props.saving ||
    !pickerOpen.value ||
    props.document.schemaVersion !== 3 ||
    image.workspaceId !== props.workspaceId ||
    pickerIdentity !== props.workspaceId ||
    pickerSource !== creativeDocumentKey(props.document)
  )
    return;
  const { schemaVersion, contentType, sizeBytes, width, height, checksum } = image;
  const evidence: ContentImageEvidence = { schemaVersion, contentType, sizeBytes, width, height, checksum };
  const ids = neutralImageIds(props.document.richText);
  const inlineCount = ids.length + (pickerRole.value === "inline" && !ids.includes(image.assetId) ? 1 : 0);
  const hasCover = pickerRole.value === "cover" || Boolean(cover.value);
  if (inlineCount + (hasCover ? 1 : 0) > MEDIA_LIMIT) {
    appMessage.warning("正文插图与封面合计最多 20 项，请先移除不需要的图片。");
    return;
  }
  evidenceById.set(image.assetId, evidence);
  if (pickerRole.value === "cover") {
    emit("change", {
      ...props.document,
      media: [
        ...props.document.media.filter((media) => media.role === "inline"),
        { assetId: image.assetId, role: "cover", image: evidence },
      ],
    });
  } else if (!richEditor.value?.insertImage(image.assetId, alt)) {
    appMessage.warning("原插入位置已改变或当前位置无法插图，请重新选择插入位置。");
    return;
  }
  pickerOpen.value = false;
}
function removeCover() {
  if (!props.readOnly && !props.saving && props.document.schemaVersion === 3) {
    emit("change", { ...props.document, media: props.document.media.filter((media) => media.role !== "cover") });
  }
}
function requestImage(target: ImageEditTarget) {
  if (!props.readOnly && !props.saving && props.document.schemaVersion >= 2) emit("editImage", target);
}
function change(field: "title" | "summary" | "markdown", value: string) {
  if (props.readOnly || props.saving) return;
  if (field === "markdown") {
    if (props.document.schemaVersion === 1) emit("change", { ...props.document, markdown: value });
  } else {
    emit("change", { ...props.document, [field]: value });
  }
}
function changeRichText(value: RichTextDocument) {
  if (!props.readOnly && !props.saving && props.document.schemaVersion !== 1) {
    emit("change", {
      ...props.document,
      richText: value,
      media: props.document.schemaVersion === 3 ? mediaFor(value) : [],
    });
  }
}
function requestEditSelection() {
  if (props.readOnly || props.saving || !props.canEditSelection || props.document.schemaVersion === 1) return;
  const selection = richEditor.value?.getTextSelection();
  if (!selection) {
    appMessage.info("请先在正文中选中同一段文字，再进行修改。");
    return;
  }
  emit("editSelection", selection);
}
function previewConversion() {
  if (props.readOnly || props.saving || !props.canConvert || props.document.schemaVersion === 3) return;
  try {
    conversion.value = {
      ...props.document,
      schemaVersion: 3,
      markdown: "",
      richText:
        props.document.schemaVersion === 1
          ? previewNeutralMarkdownConversion(props.document.markdown)
          : props.document.richText,
    };
    conversionSource = JSON.stringify(props.document);
    conversionIdentity = props.conversionKey;
    conversionOpen.value = true;
  } catch (reason) {
    appMessage.warning(reason instanceof Error ? reason.message : "无法转换，请保留原文。");
  }
}
function confirmConversion() {
  if (
    props.readOnly ||
    props.saving ||
    !props.canConvert ||
    !conversion.value ||
    conversionIdentity !== props.conversionKey ||
    conversionSource !== JSON.stringify(props.document)
  )
    return;
  emit("convert", conversion.value);
  conversionOpen.value = false;
}
watch(
  () => [props.conversionKey, props.document, props.workspaceId],
  () => {
    if (
      pickerOpen.value &&
      (pickerIdentity !== props.workspaceId || pickerSource !== creativeDocumentKey(props.document))
    ) {
      pickerOpen.value = false;
    }
    if (
      conversionOpen.value &&
      (conversionIdentity !== props.conversionKey || conversionSource !== JSON.stringify(props.document))
    ) {
      conversionOpen.value = false;
      conversion.value = null;
      appMessage.info("原稿状态已改变，请重新检查转换预览。");
    }
  }
);
function download(html = false) {
  let text: string;
  let extension: string;
  let mime: string;
  try {
    if (props.document.schemaVersion === 1) {
      text = `# ${props.document.title}\n\n${props.document.markdown}`;
      extension = "md";
      mime = "text/markdown";
    } else if (html) {
      if (props.document.media.length) throw new Error("含图片的正文请下载完整原文 JSON，当前不提供带图 HTML 导出。");
      const titleNode = document.createElement("h1");
      titleNode.textContent = props.document.title;
      text = `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><body>${titleNode.outerHTML}${neutralRichTextHtml(props.document.richText)}</body></html>`;
      extension = "html";
      mime = "text/html";
    } else {
      text = JSON.stringify(props.document, null, 2);
      extension = "json";
      mime = "application/json";
    }
  } catch (reason) {
    appMessage.warning(reason instanceof Error ? reason.message : "无法导出 HTML，请下载原文保留。");
    return;
  }
  const blob = new Blob([text], { type: `${mime};charset=utf-8` });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  const title = Array.from(props.document.title, (char) => (char.charCodeAt(0) < 32 ? "_" : char)).join("");
  anchor.download = `${title.replace(/[\\/:*?"<>|]/g, "_").slice(0, 80) || "图文作品"}.${extension}`;
  anchor.click();
  // 让浏览器完成本次下载定位后释放，不进入 Pinia 或持久缓存。
  window.setTimeout(() => URL.revokeObjectURL(url), 0);
}
</script>

<template>
  <section
    class="creative-document"
    @compositionstart="composing = true"
    @compositionend="composing = false"
    @focusout="composing = false"
  >
    <label class="creative-field">
      <span>标题</span>
      <AppInput
        :value="document.title"
        :readonly="readOnly || saving"
        :maxlength="1000"
        aria-label="作品标题"
        @update:value="change('title', $event)"
      />
    </label>
    <details>
      <summary>内容摘要</summary>
      <AppTextarea
        :value="document.summary"
        :readonly="readOnly || saving"
        :rows="3"
        :maxlength="8000"
        aria-label="内容摘要"
        @update:value="change('summary', $event)"
      />
    </details>
    <div class="creative-row">
      <div v-if="document.schemaVersion === 1" class="studio-workspace-tabs" role="group" aria-label="正文视图">
        <button type="button" :class="{ active: !preview }" :aria-pressed="!preview" @click="preview = false">
          <span class="studio-workspace-tab-label">原文</span>
        </button>
        <button type="button" :class="{ active: preview }" :aria-pressed="preview" @click="preview = true">
          <span class="studio-workspace-tab-label">预览</span>
        </button>
      </div>
      <div class="creative-row">
        <AppButton
          v-if="document.schemaVersion !== 3 && !readOnly"
          :icon="FileType2"
          :disabled="!canConvert || saving"
          @click="previewConversion"
          >{{ document.schemaVersion === 1 ? "转换为富文本" : "启用图片编辑" }}</AppButton
        >
        <AppTooltip v-if="!readOnly" title="保存正文"
          ><ToolbarButton label="保存正文" :disabled="saveDisabled || saving" @press="emit('save')"
            ><Save class="size-4" /></ToolbarButton
        ></AppTooltip>
        <AppTooltip v-if="document.schemaVersion !== 1 && !readOnly" title="修改选中文字">
          <ToolbarButton label="修改选中文字" :disabled="!canEditSelection || saving" @press="requestEditSelection">
            <WandSparkles class="size-4" />
          </ToolbarButton>
        </AppTooltip>
        <AppTooltip :title="document.schemaVersion === 1 ? '下载 Markdown' : '下载原文 JSON'"
          ><ToolbarButton :label="document.schemaVersion === 1 ? '下载 Markdown' : '下载原文 JSON'" @press="download()"
            ><Download class="size-4" /></ToolbarButton
        ></AppTooltip>
        <AppTooltip v-if="document.schemaVersion !== 1 && !document.media.length" title="下载 HTML"
          ><ToolbarButton label="下载 HTML" @press="download(true)"><FileCode2 class="size-4" /></ToolbarButton
        ></AppTooltip>
      </div>
    </div>
    <NeutralRichTextEditor
      v-if="document.schemaVersion !== 1"
      ref="richEditor"
      :key="document.schemaVersion"
      :model-value="document.richText"
      :read-only="readOnly || saving"
      :images="document.schemaVersion === 3"
      :resolve-image="resolveImage"
      :validate-images="validateImages"
      @update:model-value="changeRichText"
      @choose-image="chooseImage('inline')"
      @dialog-change="toolbarDialogOpen = $event"
    />
    <div v-if="document.schemaVersion >= 2 && !readOnly" class="creative-row">
      <AppSelect :value="insertAfter" :options="insertOptions" :disabled="saving || document.media.length >= 20"
        aria-label="AI 图片插入位置" @change="insertAfter = String($event)" />
      <AppButton :icon="WandSparkles" :disabled="saving || document.media.length >= 20"
        @click="requestImage({ operation: 'insertInline', role: 'inline', afterBlockIndex: Number(insertAfter) })"
        >AI 插入图片</AppButton>
    </div>
    <div v-if="document.schemaVersion === 3 && inlinePositions.length && !readOnly" class="creative-row">
      <AppButton v-for="(position, index) in inlinePositions" :key="position.path.join(':')"
        :icon="WandSparkles" :disabled="saving"
        @click="requestImage({ operation: 'replaceInline', role: 'inline', nodePath: position.path, sourceAssetId: position.assetId })"
        >重新创作第 {{ index + 1 }} 处插图</AppButton>
      <AppButton v-for="(position, index) in inlinePositions" :key="`crop:${position.path.join(':')}`"
        :icon="Crop" :disabled="saving"
        @click="emit('cropImage', { operation: 'crop', role: 'inline', nodePath: position.path, sourceAssetId: position.assetId })"
        >裁切第 {{ index + 1 }} 处插图</AppButton>
    </div>
    <AppTextarea
      v-else-if="!preview"
      :value="document.markdown"
      :readonly="readOnly || saving"
      class="creative-markdown"
      :rows="24"
      :maxlength="200000"
      aria-label="Markdown 正文"
      @update:value="change('markdown', $event)"
    />
    <p v-else-if="document.markdown.length > CREATIVE_PREVIEW_LIMIT">正文较长，请切换原文查看或下载。</p>
    <article v-else class="creative-prose" aria-label="正文安全预览" v-html="safePreview"></article>
    <section v-if="document.schemaVersion === 3" class="creative-input-section">
      <div class="creative-row">
        <h2>作品封面</h2>
        <template v-if="!readOnly">
          <AppButton :icon="WandSparkles" :disabled="saving || (!cover && document.media.length >= 20)"
            @click="requestImage({ operation: 'setCover', role: 'cover', ...(cover ? { sourceAssetId: cover.assetId } : {}) })"
            >AI 创作封面</AppButton>
          <AppTooltip :title="cover ? '更换封面' : '选择封面'">
            <ToolbarButton :label="cover ? '更换封面' : '选择封面'" :disabled="saving" @press="chooseImage('cover')">
              <ImagePlus class="size-4" />
            </ToolbarButton>
          </AppTooltip>
          <AppTooltip v-if="cover" title="移除封面">
            <ToolbarButton label="移除封面" :disabled="saving" @press="removeCover"
              ><Trash2 class="size-4"
            /></ToolbarButton>
          </AppTooltip>
          <AppTooltip v-if="cover" title="裁切封面">
            <ToolbarButton label="裁切封面" :disabled="saving"
              @press="emit('cropImage', { operation: 'crop', role: 'cover', sourceAssetId: cover.assetId })">
              <Crop class="size-4" />
            </ToolbarButton>
          </AppTooltip>
        </template>
      </div>
      <ImmutableImagePreview v-if="coverImage" :key="coverImage.assetId" :image="coverImage" alt="作品封面" />
      <p v-else>未选择封面</p>
    </section>
    <ImmutableImagePicker
      v-if="document.schemaVersion === 3"
      v-model:open="pickerOpen"
      :workspace-id="workspaceId"
      :disabled="readOnly || saving"
      :with-description="pickerRole === 'inline'"
      @select="selectImage"
    />
    <AppModal v-model:open="conversionOpen" title="检查转换后的正文" size="xl">
      <p>确认后新建工作稿，原稿保留在历史版本中。请核对段落、列表和表格排版。</p>
      <NeutralRichTextEditor v-if="conversion" :model-value="conversion.richText" read-only />
      <template #footer>
        <AppButton @click="conversionOpen = false">保留原文</AppButton>
        <AppButton :disabled="readOnly || saving || !canConvert" @click="confirmConversion">确认转换</AppButton>
      </template>
    </AppModal>
  </section>
</template>
