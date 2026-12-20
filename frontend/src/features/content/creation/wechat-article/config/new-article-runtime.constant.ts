import { Edit3, FileText, Flame, FormInput, Link } from "lucide-vue-next";

export const ARTICLE_CREATION_MODE_COPY = {
  manual: {
    title: "全新创作",
    desc: "不走 AI 规划，直接编辑正文",
    icon: Edit3,
  },
  hotspot: {
    title: "热点起稿",
    desc: "选择热点，生成观点稿",
    icon: Flame,
  },
  title: {
    title: "标题起稿",
    desc: "输入标题，生成初稿",
    icon: FormInput,
  },
  link: {
    title: "链接成文",
    desc: "粘贴链接，重写成文",
    icon: Link,
  },
  file: {
    title: "资料成文",
    desc: "上传资料，整理成稿",
    icon: FileText,
  },
};

export const PREVIEW_INLINE_BLOCK_TAGS = ["span", "strong", "b", "em", "i", "u", "s", "a", "mark", "code"];

export const PREVIEW_INTERACTIVE_SELECTOR =
  "[data-preview-block-index], [data-preview-source-index], [data-preview-target='title'], [data-preview-source-role='title'], [data-template-asset-id], [data-ww-source='template-asset'], [data-template-component-root='1']";

export const PREVIEW_INLINE_EDITABLE_SELECTOR = "[data-preview-source-role], [data-preview-source-index]";

export const PREVIEW_OUTSIDE_SELECTION_KEEP_SELECTORS = [
  ".preview-editor-modal-footer",
  ".template-asset-sidebar",
  ".rte-toolbar-stack",
  ".writer-assistant-handoff",
  "[role='dialog']",
  "[data-floating-layer='true']",
];
