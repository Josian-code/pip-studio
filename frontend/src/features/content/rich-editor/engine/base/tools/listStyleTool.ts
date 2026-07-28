export type RichEditorListTag = "ul" | "ol";

export type RichEditorListStyleOption = {
  label: string;
  value: string;
  marker: string;
  tag: RichEditorListTag;
};

export const richEditorListStyleOptions: RichEditorListStyleOption[] = [
  { label: "大圆圈", value: "circle", marker: "○", tag: "ul" },
  { label: "小黑点", value: "disc", marker: "•", tag: "ul" },
  { label: "小方块", value: "square", marker: "▪", tag: "ul" },
  { label: "1,2,3...", value: "decimal", marker: "1.", tag: "ol" },
  { label: "a,b,c...", value: "lower-alpha", marker: "a.", tag: "ol" },
  { label: "i,ii,iii...", value: "lower-roman", marker: "i.", tag: "ol" },
  { label: "A,B,C...", value: "upper-alpha", marker: "A.", tag: "ol" },
  { label: "I,II,III...", value: "upper-roman", marker: "I.", tag: "ol" },
];

export function findRichEditorListStyle(
  value: unknown,
  options: RichEditorListStyleOption[] = richEditorListStyleOptions
): RichEditorListStyleOption | null {
  const normalized = String(value || "").trim();
  return options.find((item) => item.value === normalized) || null;
}
