import type { Node as ProseMirrorNode } from "@tiptap/pm/model";
import type { Selection } from "@tiptap/pm/state";

/** 同一段落的连续文本范围，与服务端 UTF-16 及 doc/content 定位保持一致。 */
export interface NeutralTextRange {
  blockPath: number[];
  startChildIndex: number;
  startOffset: number;
  endChildIndex: number;
  endOffset: number;
}

/** 单节点保留原协议，跨 marks 只使用显式 v2，不能混传两套定位。 */
export type NeutralTextSelection = {
  selectionVersion?: 1;
  range?: never;
  path: number[];
  startOffset: number;
  endOffset: number;
  selectedText: string;
} | {
  selectionVersion: 2;
  range: NeutralTextRange;
  path?: never;
  startOffset?: never;
  endOffset?: never;
  selectedText: string;
};

function splitsSurrogate(text: string, offset: number) {
  return offset > 0 && offset < text.length
    && text.charCodeAt(offset - 1) >= 0xd800 && text.charCodeAt(offset - 1) <= 0xdbff
    && text.charCodeAt(offset) >= 0xdc00 && text.charCodeAt(offset) <= 0xdfff;
}

/** 使用真实 ProseMirror 范围；跨段、表格、非文本及截断代理对明确不可用。 */
export function neutralTextSelection(doc: ProseMirrorNode, selection: Selection): NeutralTextSelection | null {
  if (selection.empty || selection.from >= selection.to || selection.to > doc.content.size) return null;
  const from = doc.resolve(selection.from);
  const to = doc.resolve(selection.to);
  if (!from.sameParent(to) || from.parent.type.name !== "paragraph") return null;
  const blockPath: number[] = [];
  for (let depth = 0; depth < from.depth; depth++) {
    if (["table", "tableRow", "tableCell", "tableHeader"].includes(from.node(depth).type.name)) return null;
    blockPath.push(from.index(depth));
  }
  const segments: { index: number; start: number; end: number; text: string }[] = [];
  let invalid = false;
  from.parent.forEach((node, offset, index) => {
    if (offset >= to.parentOffset || offset + node.nodeSize <= from.parentOffset) return;
    if (!node.isText || !node.text) { invalid = true; return; }
    const start = Math.max(0, from.parentOffset - offset);
    const end = Math.min(node.text.length, to.parentOffset - offset);
    if (splitsSurrogate(node.text, start) || splitsSurrogate(node.text, end)) { invalid = true; return; }
    segments.push({ index, start, end, text: node.text.slice(start, end) });
  });
  if (invalid || !segments.length) return null;
  const first = segments[0]!;
  const last = segments[segments.length - 1]!;
  const selectedText = segments.map((segment) => segment.text).join("");
  return segments.length === 1
    ? { path: [...blockPath, first.index], startOffset: first.start, endOffset: first.end, selectedText }
    : { selectionVersion: 2, range: { blockPath, startChildIndex: first.index, startOffset: first.start,
      endChildIndex: last.index, endOffset: last.end }, selectedText };
}
