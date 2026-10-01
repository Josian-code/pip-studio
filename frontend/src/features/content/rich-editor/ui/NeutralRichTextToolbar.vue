<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import type { Editor } from "@tiptap/vue-3";
import {
  AlignCenter,
  AlignLeft,
  AlignRight,
  Bold,
  Code,
  Eraser,
  Italic,
  Link,
  List,
  ListOrdered,
  Quote,
  Redo2,
  Strikethrough,
  Table,
  Underline,
  Undo2,
  Minus,
  Unlink,
  PaintBucket,
  Palette,
  Rows3,
  Columns3,
  Trash2,
  ImagePlus,
} from "lucide-vue-next";
import { AppButton, AppInput, AppModal, AppPopover, AppSelect, AppTooltip } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import ToolbarButton from "../engine/base/ui/toolbar/ToolbarButton.vue";
import ToolbarSeparator from "../engine/base/ui/toolbar/ToolbarSeparator.vue";
import TextColorPanel from "../engine/base/ui/tools/TextColorPanel.vue";
import HighlightPanel from "../engine/base/ui/tools/HighlightPanel.vue";
import { richEditorTextColorPresets, richEditorHighlightPresets } from "../engine/base/tools/colorTools";
import { NEUTRAL_FONT_SIZES, neutralLinkAllowed } from "../engine/neutral/neutralRichText";

const props = defineProps<{ editor: Editor; locked: boolean; revision: number; images?: boolean }>();
const emit = defineEmits<{ chooseImage: []; dialogChange: [value: boolean] }>();
const linkOpen = ref(false);
const href = ref("");
const linkError = ref("");
const tableOpen = ref(false);
const rows = ref("3");
const columns = ref("3");
const customColor = ref("#1f2d26");
const customHighlight = ref("#fff3bf");
let linkSelection: { from: number; to: number } | null = null;
watch(
  () => linkOpen.value || tableOpen.value,
  (value) => emit("dialogChange", value),
  { flush: "sync" }
);
onBeforeUnmount(() => emit("dialogChange", false));
/** 当前 Schema 支持的块和字号；选择器只修改当前选区，不改平台模板。 */
const blocks = [
  { label: "正文", value: "paragraph" },
  ...[1, 2, 3, 4, 5, 6].map((level) => ({ label: `标题 ${level}`, value: `h${level}` })),
  { label: "代码块", value: "codeBlock" },
];
const sizes = NEUTRAL_FONT_SIZES.map((value) => ({ label: value.slice(0, -2), value }));
const tableSizes = Array.from({ length: 12 }, (_, index) => ({ label: String(index + 1), value: String(index + 1) }));
const block = computed(() => {
  void props.revision;
  if (props.editor.isActive("heading")) return `h${props.editor.getAttributes("heading")["level"]}`;
  return props.editor.isActive("codeBlock") ? "codeBlock" : "paragraph";
});
const fontSize = computed(() => {
  void props.revision;
  return String(props.editor.getAttributes("textStyle")["fontSize"] || "16px");
});
const tools = computed(() => {
  void props.revision;
  const editor = props.editor;
  return [
    { label: "撤销", icon: Undo2, can: editor.can().undo(), run: () => editor.chain().focus().undo().run() },
    { label: "重做", icon: Redo2, can: editor.can().redo(), run: () => editor.chain().focus().redo().run() },
    ...[
      { name: "bold", label: "加粗", icon: Bold },
      { name: "italic", label: "斜体", icon: Italic },
      { name: "underline", label: "下划线", icon: Underline },
      { name: "strike", label: "删除线", icon: Strikethrough },
      { name: "code", label: "行内代码", icon: Code },
    ].map((tool) => ({
      ...tool,
      can: editor.can().toggleMark(tool.name),
      active: editor.isActive(tool.name),
      run: () => editor.chain().focus().toggleMark(tool.name).run(),
    })),
    ...[
      { value: "left", label: "左对齐", icon: AlignLeft },
      { value: "center", label: "居中", icon: AlignCenter },
      { value: "right", label: "右对齐", icon: AlignRight },
    ].map((tool) => ({
      ...tool,
      can: editor.can().setTextAlign(tool.value),
      active: editor.isActive({ textAlign: tool.value }),
      run: () => editor.chain().focus().setTextAlign(tool.value).run(),
    })),
    {
      label: "引用",
      icon: Quote,
      can: editor.can().toggleBlockquote(),
      active: editor.isActive("blockquote"),
      run: () => editor.chain().focus().toggleBlockquote().run(),
    },
    {
      label: "无序列表",
      icon: List,
      can: editor.can().toggleBulletList(),
      active: editor.isActive("bulletList"),
      run: () => editor.chain().focus().toggleBulletList().run(),
    },
    {
      label: "有序列表",
      icon: ListOrdered,
      can: editor.can().toggleOrderedList(),
      active: editor.isActive("orderedList"),
      run: () => editor.chain().focus().toggleOrderedList().run(),
    },
    {
      label: "分隔线",
      icon: Minus,
      can: editor.can().setHorizontalRule(),
      run: () => editor.chain().focus().setHorizontalRule().run(),
    },
    {
      label: "取消链接",
      icon: Unlink,
      can: editor.isActive("link"),
      run: () => editor.chain().focus().extendMarkRange("link").unsetLink().run(),
    },
    {
      label: "清除格式",
      icon: Eraser,
      can: true,
      run: () => editor.chain().focus().unsetAllMarks().clearNodes().run(),
    },
  ];
});
const tableTools = computed(() => {
  void props.revision;
  const editor = props.editor;
  if (!editor.isActive("table")) return [];
  return [
    {
      label: "添加行",
      icon: Rows3,
      can: editor.can().addRowAfter(),
      run: () => editor.chain().focus().addRowAfter().run(),
    },
    {
      label: "删除行",
      icon: Minus,
      can: editor.can().deleteRow(),
      run: () => editor.chain().focus().deleteRow().run(),
    },
    {
      label: "添加列",
      icon: Columns3,
      can: editor.can().addColumnAfter(),
      run: () => editor.chain().focus().addColumnAfter().run(),
    },
    {
      label: "删除列",
      icon: Minus,
      can: editor.can().deleteColumn(),
      run: () => editor.chain().focus().deleteColumn().run(),
    },
    {
      label: "删除表格",
      icon: Trash2,
      can: editor.can().deleteTable(),
      run: () => editor.chain().focus().deleteTable().run(),
    },
  ];
});

function setBlock(value: unknown) {
  if (props.locked) return;
  const chain = props.editor.chain().focus();
  const selected = String(value);
  if (selected === "paragraph") chain.setParagraph().run();
  else if (selected === "codeBlock") chain.setCodeBlock().run();
  else {
    const level = Number(selected.slice(1));
    if ([1, 2, 3, 4, 5, 6].includes(level)) chain.setHeading({ level: level as 1 | 2 | 3 | 4 | 5 | 6 }).run();
  }
}
function setFontSize(value: unknown) {
  if (!props.locked && NEUTRAL_FONT_SIZES.includes(String(value))) {
    props.editor.chain().focus().setFontSize(String(value)).run();
  }
}
function pickColor(value: unknown, highlight: boolean) {
  if (props.locked || !/^#[a-f\d]{6}$/i.test(String(value))) return;
  if (highlight) {
    customHighlight.value = String(value);
    props.editor
      .chain()
      .focus()
      .setHighlight({ color: String(value) })
      .run();
  } else {
    customColor.value = String(value);
    props.editor.chain().focus().setColor(String(value)).run();
  }
}
function openLink() {
  if (props.locked) return;
  const { from, to } = props.editor.state.selection;
  linkSelection = { from, to };
  href.value = String(props.editor.getAttributes("link")["href"] ?? "");
  linkError.value = "";
  linkOpen.value = true;
}
function applyLink() {
  if (props.locked || !linkSelection) return;
  if (!neutralLinkAllowed(href.value)) {
    linkError.value = "请输入不含账号密码的完整 HTTP 或 HTTPS 地址。";
    return;
  }
  props.editor
    .chain()
    .focus()
    .setTextSelection(linkSelection)
    .extendMarkRange("link")
    .setLink({ href: href.value })
    .run();
  linkOpen.value = false;
}
function insertTable() {
  if (props.locked) return;
  const accepted = props.editor
    .chain()
    .focus()
    .insertTable({
      rows: Number(rows.value),
      cols: Number(columns.value),
      withHeaderRow: true,
    })
    .run();
  if (accepted) tableOpen.value = false;
  else appMessage.warning("当前位置无法插入表格。");
}
</script>

<template>
  <div class="neutral-rich-toolbar" role="toolbar" aria-label="图文格式工具">
    <AppSelect
      :value="block"
      :options="blocks"
      :disabled="locked"
      class="neutral-block-select"
      aria-label="段落格式"
      @update:value="setBlock"
    />
    <AppSelect
      :value="fontSize"
      :options="sizes"
      :disabled="locked"
      class="neutral-size-select"
      aria-label="字号"
      @update:value="setFontSize"
    />
    <ToolbarSeparator />
    <AppTooltip v-if="images" title="插入图片">
      <ToolbarButton label="插入图片" :disabled="locked" @press="!locked && emit('chooseImage')">
        <ImagePlus class="size-4" />
      </ToolbarButton>
    </AppTooltip>
    <AppTooltip v-for="tool in tools" :key="tool.label" :title="tool.label">
      <ToolbarButton
        :label="tool.label"
        :active="'active' in tool && tool.active"
        :disabled="locked || !tool.can"
        @press="!locked && tool.run()"
      >
        <component :is="tool.icon" class="size-4" />
      </ToolbarButton>
    </AppTooltip>
    <AppPopover trigger="click">
      <template #content="{ close }">
        <TextColorPanel
          :presets="richEditorTextColorPresets"
          :custom-color="customColor"
          @pick="
            pickColor($event, false);
            close();
          "
        />
      </template>
      <AppTooltip title="文字颜色"
        ><ToolbarButton label="文字颜色" :disabled="locked"><Palette class="size-4" /></ToolbarButton
      ></AppTooltip>
    </AppPopover>
    <AppPopover trigger="click">
      <template #content="{ close }">
        <HighlightPanel
          :presets="richEditorHighlightPresets"
          :custom-color="customHighlight"
          @pick="
            pickColor($event, true);
            close();
          "
        />
      </template>
      <AppTooltip title="高亮颜色"
        ><ToolbarButton label="高亮颜色" :disabled="locked"><PaintBucket class="size-4" /></ToolbarButton
      ></AppTooltip>
    </AppPopover>
    <AppTooltip title="设置链接"
      ><ToolbarButton label="设置链接" :disabled="locked" @press="openLink"><Link class="size-4" /></ToolbarButton
    ></AppTooltip>
    <AppTooltip title="插入表格"
      ><ToolbarButton label="插入表格" :disabled="locked" @press="tableOpen = true"
        ><Table class="size-4" /></ToolbarButton
    ></AppTooltip>
    <AppTooltip v-for="tool in tableTools" :key="tool.label" :title="tool.label">
      <ToolbarButton :label="tool.label" :disabled="locked || !tool.can" @press="!locked && tool.run()"
        ><component :is="tool.icon" class="size-4"
      /></ToolbarButton>
    </AppTooltip>
    <AppModal v-model:open="linkOpen" title="设置链接" size="md">
      <AppInput v-model:value="href" type="url" :maxlength="2048" aria-label="链接地址" :disabled="locked" />
      <p v-if="linkError" role="alert">{{ linkError }}</p>
      <template #footer
        ><AppButton @click="linkOpen = false">取消</AppButton
        ><AppButton :disabled="locked" @click="applyLink">确认</AppButton></template
      >
    </AppModal>
    <AppModal v-model:open="tableOpen" title="插入表格" size="md">
      <div class="neutral-table-fields">
        <label
          >行数<AppSelect v-model:value="rows" :options="tableSizes" :disabled="locked" aria-label="表格行数"
        /></label>
        <label
          >列数<AppSelect v-model:value="columns" :options="tableSizes" :disabled="locked" aria-label="表格列数"
        /></label>
      </div>
      <template #footer
        ><AppButton @click="tableOpen = false">取消</AppButton
        ><AppButton :disabled="locked" @click="insertTable">插入</AppButton></template
      >
    </AppModal>
  </div>
</template>
