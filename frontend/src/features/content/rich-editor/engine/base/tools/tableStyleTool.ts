export type RichEditorTableHeaderPreset = {
  label: string;
  value: string;
  theme?: boolean | undefined;
};

export function createRichEditorTableHeaderPresets(themeValue: string): RichEditorTableHeaderPreset[] {
  return [
    { label: "主题渐变", value: themeValue, theme: true },
    { label: "浅绿", value: "#f3f8f4" },
    { label: "浅蓝", value: "#e6f4ff" },
    { label: "浅黄", value: "#fff7d6" },
    { label: "浅橙", value: "#fff4e5" },
    { label: "浅红", value: "#fff1f0" },
    { label: "浅灰", value: "#f5f5f5" },
  ];
}
