import type { RichTextNode } from "@/entities/content";
import type { NeutralTextSelection } from "@/features/content/rich-editor";
import type { ContentDocument } from "../api/content-revision.api";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import { collectHtmlSourceLogicalBlocks } from "../wechat-article/lib/htmlSourceBlocks";
import { renderWorkbenchDocument, type WorkbenchImageUrls } from "../lib/workbench-document-bridge";
import type { WriterWorkbenchQualityOptions, WriterWorkbenchHumanizeOptions } from "../wechat-article/engine/runtime/writerWorkbenchHost";

export interface CreativeArticleWorkbenchActions {
  save: () => Promise<boolean>;
  generate: () => Promise<unknown> | void;
  cancelGeneration: () => Promise<unknown> | void;
  back: () => Promise<unknown> | void;
  publish: () => Promise<unknown> | void;
  checkQuality: (options: WriterWorkbenchQualityOptions) => Promise<unknown> | void;
  humanize: (options: WriterWorkbenchHumanizeOptions) => Promise<unknown> | void;
  cancelReview: () => Promise<unknown> | void;
  handoffSelection: (selection: NeutralTextSelection, instruction: string) => boolean;
  editSelection: (selection: NeutralTextSelection, instruction: string, operation?: "replace" | "insertAfter") => Promise<unknown>;
  editImage: (target: ImageEditTarget, prompt: string) => Promise<unknown>;
}

/** 原编辑器按逻辑块定位；中立正文插图按真实节点定位，不能把二者的索引混用。 */
export function workbenchImageTarget(value: ContentDocument, urls: WorkbenchImageUrls,
  request: { purpose?: string; sourceUrl?: string; blockIndex?: number }): ImageEditTarget {
  if (value.schemaVersion !== 3) throw new Error("请先启用图片编辑。");
  const cover = value.media.find((media) => media.role === "cover");
  if (request.purpose === "cover") return { operation: "setCover", role: "cover",
    ...(cover ? { sourceAssetId: cover.assetId } : {}) };
  const root = document.createElement("div");
  root.innerHTML = renderWorkbenchDocument(value, urls);
  const blocks = collectHtmlSourceLogicalBlocks(root);
  const block = Number.isInteger(request.blockIndex) ? blocks[request.blockIndex!] : undefined;
  if (request.sourceUrl) {
    const matches = [...(block ?? root).querySelectorAll("img")]
      .filter((image) => image.getAttribute("src") === request.sourceUrl);
    if (matches.length !== 1) throw new Error("无法确定原图片位置，请在正文中选择要更换的图片。");
    const imageIndex = [...root.querySelectorAll("img")].indexOf(matches[0]!);
    const images: { nodePath: number[]; sourceAssetId: string }[] = [];
    function visit(nodes: RichTextNode[], path: number[] = []) {
      nodes.forEach((node, index) => {
        const nodePath = [...path, index];
        if (node.type === "image") images.push({ nodePath, sourceAssetId: String(node.attrs?.["assetId"]) });
        if (node.content) visit(node.content, nodePath);
      });
    }
    visit(value.richText.content);
    const target = images[imageIndex];
    if (!target) throw new Error("原图片位置已改变，请重新选择。");
    return { operation: "replaceInline", role: "inline", ...target };
  }
  if (request.purpose === "replace") throw new Error("原图片尚未生成，请先插入图片。");
  if (request.blockIndex == null || request.blockIndex === -1)
    return { operation: "insertInline", role: "inline", afterBlockIndex: value.richText.content.length - 1 };
  if (!block) throw new Error("插图位置已改变，请重新选择。");
  let top: HTMLElement = block;
  while (top.parentElement && top.parentElement !== root) top = top.parentElement;
  const afterBlockIndex = [...root.children].indexOf(top);
  if (afterBlockIndex < 0 || afterBlockIndex >= value.richText.content.length)
    throw new Error("插图位置已改变，请重新选择。");
  return { operation: "insertInline", role: "inline", afterBlockIndex };
}

/** 以原工作台的实际块和选区偏移定位，重复文字不能用 indexOf 猜中第一处。 */
export function workbenchTextSelection(value: ContentDocument, html: string, blockIndex: number,
  start: number, end: number, allowCaret = false): NeutralTextSelection | null {
  if (value.schemaVersion !== 2 && value.schemaVersion !== 3) return null;
  const root = document.createElement("div");
  root.innerHTML = html;
  const block = collectHtmlSourceLogicalBlocks(root)[blockIndex];
  if (!block || !Number.isInteger(start) || !Number.isInteger(end) || start < 0 || end < start || end === start && !allowCaret
      || end > (block.textContent?.length ?? 0)) return null;
  const prefix = document.createRange();
  prefix.selectNodeContents(root);
  prefix.setEnd(block, 0);
  const from = prefix.toString().length + start;
  const to = prefix.toString().length + end;
  const sourceText = root.textContent ?? "";
  if ([from, to].some((point) => point > 0 && point < sourceText.length
    && /[\uD800-\uDBFF]/.test(sourceText[point - 1]!) && /[\uDC00-\uDFFF]/.test(sourceText[point]!))) return null;
  if (allowCaret && from === to) {
    const textOf = (node: RichTextNode): string => node.text ?? (node.content ?? []).map(textOf).join("");
    if (value.richText.content.map(textOf).join("") !== sourceText) return null;
  }
  let sourceTop = block;
  while (sourceTop.parentElement && sourceTop.parentElement !== root) sourceTop = sourceTop.parentElement;
  const sourceTopIndex = [...root.children].indexOf(sourceTop);
  let offset = 0;
  let result: NeutralTextSelection | null = null;
  let caretMatches = 0;
  function visit(node: RichTextNode, path: number[], table = false) {
    const inTable = table || node.type === "table";
    if (node.text) { offset += node.text.length; return; }
    if (node.type === "paragraph" && !inTable) {
      const paragraphStart = offset;
      if (allowCaret && from === to && path[0] === sourceTopIndex) {
        const children = node.content ?? [];
        const length = children.reduce((total, child) => total + (child.text?.length ?? 0), 0);
        if (from >= offset && from <= offset + length) {
          if (!children.length) {
            result = { selectionVersion: 2, range: { blockPath: path, startChildIndex: 0, startOffset: 0,
              endChildIndex: 0, endOffset: 0 }, selectedText: "" };
            caretMatches++;
          } else {
            let position = offset;
            for (const [index, child] of children.entries()) {
              const text = child.text ?? "";
              if (child.type === "text" && from >= position && from <= position + text.length) {
                const point = from - position;
                result = { path: [...path, index], startOffset: point, endOffset: point, selectedText: "" };
                caretMatches++;
                break;
              }
              position += text.length;
            }
          }
        }
        offset = paragraphStart + length;
        return;
      }
      const segments: { index: number; start: number; end: number; text: string }[] = [];
      let invalid = false;
      for (const [index, child] of (node.content ?? []).entries()) {
        const text = child.text ?? "";
        const next = offset + text.length;
        if (offset < to && next > from) {
          if (child.type !== "text") invalid = true;
          segments.push({ index, start: Math.max(0, from - offset), end: Math.min(text.length, to - offset), text });
        }
        offset = next;
      }
      const first = segments[0];
      const last = segments.at(-1);
      if (!invalid && first && last) {
        const selectedText = segments.map((part) => part.text.slice(part.start, part.end)).join("");
        if (selectedText === block!.textContent?.slice(start, end)) {
          result = first.index === last.index
            ? { path: [...path, first.index], startOffset: first.start, endOffset: first.end, selectedText }
            : { selectionVersion: 2, range: { blockPath: path, startChildIndex: first.index, startOffset: first.start,
              endChildIndex: last.index, endOffset: last.end }, selectedText };
        }
      }
      return;
    }
    node.content?.forEach((child, index) => visit(child, [...path, index], inTable));
  }
  value.richText.content.forEach((node, index) => visit(node, [index]));
  return allowCaret && from === to && caretMatches !== 1 ? null : result;
}
