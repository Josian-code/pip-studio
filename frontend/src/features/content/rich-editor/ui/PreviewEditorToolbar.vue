<script setup lang="ts">
import {
  AlignCenter,
  AlignLeft,
  AlignRight,
  PaintBucket,
  Bold,
  SeparatorHorizontal,
  Eraser,
  Code,
  Copy,
  Edit3,
  Type,
  Italic,
  Link,
  ListOrdered,
  Image,
  BookOpen,
  Redo2,
  Bot,
  Save,
  Strikethrough,
  Table,
  Underline,
  Undo2,
  List,
} from "lucide-vue-next";

import { inputValueFromEvent, optionString } from "../engine/base/types";
import type { RichEditorQuotePreset } from "../engine/base/types";
import { usePreviewEditorToolbarUi } from "../engine/plugins/toolbar/usePreviewEditorToolbarUi";
import type { PreviewEditorToolbarActions } from "../types";

interface PreviewEditorToolbarProps {
  actions?: PreviewEditorToolbarActions | undefined;
  activePalette?: string | undefined;
  currentBlockValue?: string | undefined;
  customHighlightColor?: string | undefined;
  customQuoteBgColor?: string | undefined;
  customTextColor?: string | undefined;
  isActive?: ((name: string) => boolean) | undefined;
  quoteBgPresetOptions?: RichEditorQuotePreset[] | undefined;
  readOnly?: boolean | undefined;
  saving?: boolean | undefined;
}

const props = withDefaults(defineProps<PreviewEditorToolbarProps>(), {
  actions: () => ({}),
  activePalette: "",
  currentBlockValue: "paragraph",
  customHighlightColor: "#fff3bf",
  customQuoteBgColor: "#f5f5ff",
  customTextColor: "#1d1d1f",
  isActive: () => false,
  quoteBgPresetOptions: () => [],
  readOnly: false,
  saving: false,
});

const emit = defineEmits<{
  "update:customHighlightColor": [value: string];
  "update:customQuoteBgColor": [value: string];
  "update:customTextColor": [value: string];
}>();

type PreviewToolbarModelEvent = "update:customHighlightColor" | "update:customQuoteBgColor" | "update:customTextColor";

function emitToolbarModel(name: PreviewToolbarModelEvent, value: string) {
  if (name === "update:customHighlightColor") {
    emit("update:customHighlightColor", value);
    return;
  }
  if (name === "update:customQuoteBgColor") {
    emit("update:customQuoteBgColor", value);
    return;
  }
  emit("update:customTextColor", value);
}

const {
  blockOptions,
  highlightPresets,
  invoke,
  textColorPresets,
  updateCustomHighlightColor,
  updateCustomQuoteBgColor,
  updateCustomTextColor,
} = usePreviewEditorToolbarUi(props, emitToolbarModel);

function selectBlock(event: Event) {
  invoke("setBlock", inputValueFromEvent(event));
}
</script>

<template>
  <div class="article-preview-toolbar" @mousedown="invoke('rememberSelection')">
    <button
      type="button"
      class="toolbar-icon"
      title="撤销"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('undo')"
    >
      <Undo2 />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="重做"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('redo')"
    >
      <Redo2 />
    </button>

    <span class="toolbar-separator" aria-hidden="true"></span>

    <select class="toolbar-select" :value="currentBlockValue" :disabled="readOnly" title="块类型" @change="selectBlock">
      <option v-for="item in blockOptions" :key="item.value" :value="item.value">{{ item.label }}</option>
    </select>

    <button
      type="button"
      class="toolbar-icon"
      title="加粗"
      :class="{ active: isActive('bold') }"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('toggleBold')"
    >
      <Bold />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="斜体"
      :class="{ active: isActive('italic') }"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('toggleItalic')"
    >
      <Italic />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="下划线"
      :class="{ active: isActive('underline') }"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('toggleUnderline')"
    >
      <Underline />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="删除线"
      :class="{ active: isActive('strike') }"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('toggleStrike')"
    >
      <Strikethrough />
    </button>

    <div class="toolbar-popover-wrap">
      <button
        type="button"
        class="toolbar-icon"
        title="文字颜色"
        :disabled="readOnly"
        @mousedown.prevent
        @click="invoke('openPalette', 'text')"
      >
        <Type />
      </button>
      <div v-if="activePalette === 'text'" class="toolbar-popover" @mousedown.stop>
        <strong>文字颜色</strong>
        <div class="toolbar-swatch-grid">
          <button
            v-for="item in textColorPresets"
            :key="item.value"
            type="button"
            class="toolbar-swatch"
            :style="{ backgroundColor: item.value }"
            :aria-label="`文字颜色：${item.label}`"
            @mousedown.prevent
            @click="invoke('applyTextColor', item.value)"
          ></button>
        </div>
        <label class="toolbar-custom-color">
          <span>自定义</span>
          <input
            :value="customTextColor"
            type="color"
            @mousedown="invoke('rememberSelection')"
            @input="updateCustomTextColor"
          />
        </label>
      </div>
    </div>
    <div class="toolbar-popover-wrap">
      <button
        type="button"
        class="toolbar-icon"
        title="文字背景色"
        :disabled="readOnly"
        @mousedown.prevent
        @click="invoke('openPalette', 'highlight')"
      >
        <PaintBucket />
      </button>
      <div v-if="activePalette === 'highlight'" class="toolbar-popover" @mousedown.stop>
        <strong>文字背景色</strong>
        <div class="toolbar-swatch-grid">
          <button
            v-for="item in highlightPresets"
            :key="item.value"
            type="button"
            class="toolbar-swatch"
            :style="{ backgroundColor: item.value }"
            :aria-label="`文字背景色：${item.label}`"
            @mousedown.prevent
            @click="invoke('applyHighlightColor', item.value)"
          ></button>
        </div>
        <label class="toolbar-custom-color">
          <span>自定义</span>
          <input
            :value="customHighlightColor"
            type="color"
            @mousedown="invoke('rememberSelection')"
            @input="updateCustomHighlightColor"
          />
        </label>
      </div>
    </div>

    <span class="toolbar-separator" aria-hidden="true"></span>

    <button
      type="button"
      class="toolbar-icon"
      title="左对齐"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('alignLeft')"
    >
      <AlignLeft />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="居中"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('alignCenter')"
    >
      <AlignCenter />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="右对齐"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('alignRight')"
    >
      <AlignRight />
    </button>

    <span class="toolbar-separator" aria-hidden="true"></span>

    <button
      type="button"
      class="toolbar-icon"
      title="引用块"
      :class="{ active: isActive('blockquote') }"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('toggleQuoteBlock')"
    >
      <BookOpen />
    </button>
    <div class="toolbar-popover-wrap">
      <button
        type="button"
        class="toolbar-icon"
        title="引用块颜色"
        :disabled="readOnly"
        @mousedown.prevent
        @click="invoke('openPalette', 'quote')"
      >
        <SeparatorHorizontal />
      </button>
      <div v-if="activePalette === 'quote'" class="toolbar-popover is-wide" @mousedown.stop>
        <strong>引用块颜色</strong>
        <span class="toolbar-popover-hint">左侧深色标记，正文使用同色系浅底。</span>
        <div class="quote-swatch-grid">
          <button
            v-for="item in quoteBgPresetOptions"
            :key="`${item.value}-${item.accent}`"
            type="button"
            class="toolbar-swatch is-quote"
            :style="{ '--quote-bg': optionString(item.value), '--quote-accent': optionString(item.accent) }"
            :aria-label="`引用块颜色：${item.label}`"
            @mousedown.prevent
            @click="invoke('applyQuoteBackground', item.value)"
          ></button>
        </div>
        <label class="toolbar-custom-color">
          <span>自定义</span>
          <input
            :value="customQuoteBgColor"
            type="color"
            @mousedown="invoke('rememberSelection')"
            @input="updateCustomQuoteBgColor"
          />
        </label>
      </div>
    </div>

    <span class="toolbar-separator" aria-hidden="true"></span>

    <button
      type="button"
      class="toolbar-icon"
      title="无序列表"
      :class="{ active: isActive('bulletList') }"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('toggleBulletList')"
    >
      <List />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="有序列表"
      :class="{ active: isActive('orderedList') }"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('toggleOrderedList')"
    >
      <ListOrdered />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="链接"
      :class="{ active: isActive('link') }"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('setLink')"
    >
      <Link />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="取消链接"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('clearLink')"
    >
      <Eraser />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="图片"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('openImageDialog')"
    >
      <Image />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="表格"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('openTablePicker')"
    >
      <Table />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="分割线"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('insertDivider')"
    >
      <SeparatorHorizontal />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="行内代码"
      :class="{ active: isActive('code') }"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('toggleCode')"
    >
      <Code />
    </button>
    <button
      type="button"
      class="toolbar-icon"
      title="清除格式"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('clearFormatting')"
    >
      <Eraser />
    </button>

    <span class="toolbar-separator" aria-hidden="true"></span>

    <button
      type="button"
      class="toolbar-ai"
      title="AI 润色"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('openAi', 'polish')"
    >
      <Bot />
      <span>润色</span>
    </button>
    <button
      type="button"
      class="toolbar-ai"
      title="段落扩写"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('openAi', 'expand')"
    >
      <Edit3 />
      <span>扩写</span>
    </button>
    <button
      type="button"
      class="toolbar-ai"
      title="缩写"
      :disabled="readOnly"
      @mousedown.prevent
      @click="invoke('openAi', 'shorten')"
    >
      <Bot />
      <span>缩写</span>
    </button>
    <button type="button" class="toolbar-ai" title="复制全文" @mousedown.prevent @click="invoke('copyArticleContent')">
      <Copy />
      <span>复制全文</span>
    </button>

    <span class="toolbar-spacer"></span>

    <button
      type="button"
      class="toolbar-save"
      title="保存正文"
      :disabled="readOnly || saving"
      @mousedown.prevent
      @click="invoke('save')"
    >
      <Save />
      <span>{{ saving ? "保存中" : "保存" }}</span>
    </button>
  </div>
</template>

<style scoped src="../styles/PreviewEditorToolbar.css"></style>
