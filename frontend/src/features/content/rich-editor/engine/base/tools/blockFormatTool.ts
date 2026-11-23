export const richEditorHeadingTags: string[] = ["h1", "h2", "h3", "h4", "h5", "h6", "h7"];

export type RichEditorBlockFormatValue = string;

export type RichEditorBlockFormatOption = {
  label: string;
  value: RichEditorBlockFormatValue;
};

export const richEditorBlockFormatOptions: RichEditorBlockFormatOption[] = [
  { label: "正文", value: "paragraph" },
  ...richEditorHeadingTags.map((tag) => ({ label: tag.toUpperCase(), value: tag })),
  { label: "代码块", value: "pre" },
];
