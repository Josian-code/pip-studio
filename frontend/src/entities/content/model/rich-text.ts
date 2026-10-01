/** 中立正文版本 2/3 的 Tiptap JSON 语法；不承载 HTML、媒体 URL 或平台字段。 */
export interface RichTextNode {
  type: string;
  attrs?: Record<string, string | number | null>;
  text?: string;
  marks?: { type: string; attrs?: Record<string, string | number | null> }[];
  content?: RichTextNode[];
}

/** 根固定为 doc，具体子节点/属性由编辑器 Schema 及后端内容 Owner 共同校验。 */
export interface RichTextDocument extends RichTextNode {
  type: "doc";
  content: RichTextNode[];
}
