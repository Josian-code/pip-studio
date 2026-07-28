export type RichEditorColorPreset = {
  label: string;
  value: string;
};

export const richEditorTextColorPresets: RichEditorColorPreset[] = [
  { label: "墨黑", value: "#1f2d26" },
  { label: "微信绿", value: "#07c160" },
  { label: "链接蓝", value: "#1677ff" },
  { label: "强调红", value: "#f5222d" },
  { label: "金橙", value: "#fa8c16" },
  { label: "中灰", value: "#63776d" },
];

export const richEditorHighlightPresets: RichEditorColorPreset[] = [
  { label: "浅黄", value: "#fff3bf" },
  { label: "浅绿", value: "#d9f7e8" },
  { label: "浅蓝", value: "#e6f4ff" },
  { label: "浅红", value: "#fff1f0" },
  { label: "浅紫", value: "#f3edff" },
  { label: "浅灰", value: "#f5f5f5" },
];
