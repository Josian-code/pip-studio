<script setup lang="ts">
import { onBeforeUnmount, ref, shallowRef, watch } from "vue";
import { Editor, EditorContent } from "@tiptap/vue-3";
import { Extension, getSchema } from "@tiptap/core";
import { Plugin } from "@tiptap/pm/state";
import type { SelectionBookmark } from "@tiptap/pm/state";
import { Fragment, Slice } from "@tiptap/pm/model";
import type { RichTextDocument } from "@/entities/content";
import { AppAlert } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import {
  createNeutralRichExtensions,
  readNeutralRichText,
  NEUTRAL_RICH_LIMITS,
  neutralImageIds,
} from "../engine/neutral/neutralRichText";
import NeutralRichTextToolbar from "./NeutralRichTextToolbar.vue";
import type { NeutralImageResolver } from "../engine/neutral/neutralImage";
import { neutralTextSelection } from "../engine/neutral/neutralTextSelection";

const props = defineProps<{
  modelValue: RichTextDocument;
  readOnly: boolean;
  images?: boolean;
  resolveImage?: NeutralImageResolver;
  validateImages?: (ids: string[]) => boolean;
}>();
const emit = defineEmits<{
  "update:modelValue": [value: RichTextDocument];
  chooseImage: [];
  dialogChange: [value: boolean];
}>();
const editor = shallowRef<Editor | null>(null);
const error = ref("");
const revision = ref(0);
let lastValue = "";
let limitNotified = false;
let imageSelection: { instanceId: string; bookmark: SelectionBookmark; value: string } | null = null;

function chooseImage() {
  if (!editor.value || props.readOnly || !props.images) return;
  imageSelection = {
    instanceId: editor.value.instanceId,
    bookmark: editor.value.state.selection.getBookmark(),
    value: JSON.stringify(editor.value.getJSON()),
  };
  emit("chooseImage");
}
function insertImage(assetId: string, alt: string): boolean {
  const current = editor.value;
  const saved = imageSelection;
  if (
    !current ||
    !saved ||
    props.readOnly ||
    !props.images ||
    current.instanceId !== saved.instanceId ||
    saved.value !== JSON.stringify(current.getJSON())
  )
    return false;
  imageSelection = null;
  const before = current.state.doc;
  current
    .chain()
    .focus()
    .command(({ tr }) => {
      tr.setSelection(saved.bookmark.resolve(tr.doc));
      return true;
    })
    .insertContent({ type: "image", attrs: { assetId, alt } })
    .run();
  return !current.state.doc.eq(before);
}
function getTextSelection() {
  const current = editor.value;
  return current && !props.readOnly ? neutralTextSelection(current.state.doc, current.state.selection) : null;
}
defineExpose({ insertImage, getTextSelection });

function mount(value: RichTextDocument) {
  editor.value?.destroy();
  editor.value = null;
  error.value = "";
  try {
    const extensions = createNeutralRichExtensions({ images: props.images, resolveImage: props.resolveImage });
    readNeutralRichText(value, getSchema(extensions), Boolean(props.images));
    if (props.images && props.validateImages && !props.validateImages(neutralImageIds(value))) {
      throw new Error("正文图片证据不完整或超出上限，请保留原稿。");
    }
    lastValue = JSON.stringify(value);
    // 文档切换重建实例和撤销栈，不能把另一份正文撤销进当前工作行。
    editor.value = new Editor({
      content: value,
      editable: !props.readOnly,
      enableContentCheck: true,
      extensions: [
        ...extensions,
        Extension.create({
          name: "neutralDocumentBounds",
          addProseMirrorPlugins() {
            return [
              new Plugin({
                filterTransaction(transaction, state) {
                  if (!transaction.docChanged) return true;
                  try {
                    const document = transaction.doc.toJSON() as RichTextDocument;
                    readNeutralRichText(document, state.schema, Boolean(props.images));
                    if (props.images && props.validateImages && !props.validateImages(neutralImageIds(document))) {
                      throw new Error("图片清单缺少原证据，或正文插图与封面合计超过 20 项。");
                    }
                    limitNotified = false;
                    return true;
                  } catch (reason) {
                    if (!limitNotified)
                      appMessage.warning(reason instanceof Error ? reason.message : "正文格式超出上限。");
                    limitNotified = true;
                    return false;
                  }
                },
              }),
            ];
          },
        }),
      ],
      editorProps: {
        attributes: {
          class: "neutral-rich-prose",
          "aria-label": "图文正文",
          role: "textbox",
          "aria-multiline": "true",
        },
        handleDOMEvents: {
          click(_view, event) {
            if (event.target instanceof Element && event.target.closest("a")) {
              event.preventDefault();
              return true;
            }
            return false;
          },
        },
        handlePaste(view, event) {
          if (props.readOnly) return true;
          const data = event.clipboardData;
          if (data?.files.length) {
            appMessage.warning("请通过图片选择上传插图，原正文未改变。");
            return true;
          }
          const text = data?.getData("text/plain");
          if (!text) return true;
          if (text.length > NEUTRAL_RICH_LIMITS.characters) {
            appMessage.warning("粘贴文字超过正文上限，原稿未改变。");
            return true;
          }
          const before = view.state.doc;
          // 本批不导入剪贴板 HTML/媒体；使用 ProseMirror Slice 处理文字插入与撤销。
          if (view.state.selection.$from.parent.type.spec.code) {
            view.dispatch(view.state.tr.insertText(text).scrollIntoView());
          } else {
            const lines = text.replace(/\r\n?/g, "\n").split("\n");
            if (lines.length > NEUTRAL_RICH_LIMITS.nodes) {
              appMessage.warning("粘贴段落超过正文上限，原稿未改变。");
              return true;
            }
            const paragraphs = lines.map((line) =>
              view.state.schema.nodes["paragraph"]!.create(null, line ? view.state.schema.text(line) : null)
            );
            view.dispatch(
              view.state.tr.replaceSelection(Slice.maxOpen(Fragment.fromArray(paragraphs))).scrollIntoView()
            );
          }
          if (data?.getData("text/html") && !view.state.doc.eq(before)) {
            appMessage.info("已按纯文本粘贴，未带入原格式。");
          }
          return true;
        },
        handleDrop(_view, _event, _slice, moved) {
          if (props.readOnly) return true;
          if (moved) return false;
          appMessage.warning("当前不接收外部拖入内容，原正文未改变。");
          return true;
        },
      },
      onUpdate({ editor: current }) {
        if (props.readOnly) return;
        const result = current.getJSON() as RichTextDocument;
        lastValue = JSON.stringify(result);
        emit("update:modelValue", result);
      },
      onTransaction() {
        revision.value++;
      },
      onContentError() {
        error.value = "正文结构无法无损打开，原稿仍保留，请下载原文并核对。";
        editor.value?.setEditable(false, false);
      },
    });
  } catch (reason) {
    editor.value?.destroy();
    editor.value = null;
    error.value = reason instanceof Error ? reason.message : "正文无法无损打开，请保留原稿。";
  }
}

watch(
  () => props.modelValue,
  (value) => {
    if (JSON.stringify(value) !== lastValue) mount(value);
  },
  { immediate: true }
);
watch(
  () => props.readOnly,
  (value) => editor.value?.setEditable(!value && !error.value, false)
);
onBeforeUnmount(() => editor.value?.destroy());
</script>

<template>
  <div class="neutral-rich-editor">
    <AppAlert v-if="error" type="warning" :message="error" />
    <template v-else-if="editor">
      <NeutralRichTextToolbar
        v-if="!readOnly"
        :key="editor.instanceId"
        :editor="editor"
        :locked="readOnly"
        :revision="revision"
        :images="images"
        @choose-image="chooseImage"
        @dialog-change="emit('dialogChange', $event)"
      />
      <div class="neutral-rich-scroll"><EditorContent :editor="editor" /></div>
    </template>
  </div>
</template>

<style src="../styles/NeutralRichTextEditor.css"></style>
