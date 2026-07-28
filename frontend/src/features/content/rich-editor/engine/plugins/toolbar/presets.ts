export type RichEditorLabeledPreset = {
  label: string;
  value: string;
};

export type RichEditorQuotePreset = RichEditorLabeledPreset & {
  accent: string;
};

export const previewTextColorPresets: RichEditorLabeledPreset[] = [
  { label: "墨黑", value: "#1d1d1f" },
  { label: "链接蓝", value: "#1677ff" },
  { label: "AI 紫", value: "#5e5ce6" },
  { label: "微信绿", value: "#07c160" },
  { label: "强调红", value: "#f5222d" },
  { label: "金橙", value: "#fa8c16" },
  { label: "中灰", value: "#63776d" },
];

export const previewHighlightPresets: RichEditorLabeledPreset[] = [
  { label: "浅黄", value: "#fff3bf" },
  { label: "浅绿", value: "#d9f7e8" },
  { label: "浅蓝", value: "#e6f4ff" },
  { label: "浅红", value: "#fff1f0" },
  { label: "浅紫", value: "#f3edff" },
  { label: "浅灰", value: "#f5f5f5" },
];

export const previewQuoteBgPresets: RichEditorQuotePreset[] = [
  { label: "蓝紫", value: "#f5f5ff", accent: "#5e5ce6" },
  { label: "蓝", value: "#e8f3ff", accent: "#1677ff" },
  { label: "橙", value: "#fff4e5", accent: "#fa8c16" },
  { label: "红", value: "#fff1f0", accent: "#ff4d4f" },
  { label: "紫", value: "#f3edff", accent: "#722ed1" },
  { label: "灰", value: "#f5f5f5", accent: "#8c8c8c" },
];

export const previewTableHeaderPresets: RichEditorLabeledPreset[] = [
  { label: "浅蓝紫", value: "#f5f5ff" },
  { label: "浅蓝", value: "#e6f4ff" },
  { label: "浅黄", value: "#fff7d6" },
  { label: "浅橙", value: "#fff4e5" },
  { label: "浅红", value: "#fff1f0" },
  { label: "浅灰", value: "#f5f5f5" },
];
