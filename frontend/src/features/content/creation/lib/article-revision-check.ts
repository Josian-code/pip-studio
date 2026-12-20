import type { RichTextNode } from "@/entities/content";
import type { ContentDocument } from "../api/content-revision.api";

function paragraphText(node: RichTextNode): string {
  if (node.type === "hardBreak") return "\n";
  return node.text ?? node.content?.map(paragraphText).join("") ?? "";
}

// 只比较文字和出现次数。保留原句给作者判断，避免自动替换等价改写。
function details(text: string) {
  const tokens = text.replace(/：/gu, ":").match(/\d{1,2}:\d{2}|\d+(?:\.\d+)?(?:%|％|万|亿|元|年|月|日|人|次|点|时|分|小时|天|周|岁)?|每?周[一二三四五六日天]|预计|有望|可能|尚未|暂未|不含|仅限|仅|不超过|不低于|至少|最多|试行|暂定|免费|全部|全市|每天|每日|不得|无需|禁止/gu);
  return (tokens ?? []).map((token) => token.replace("％", "%"));
}

export function changedArticleDetails(original?: ContentDocument, candidate?: ContentDocument | null) {
  if (!original?.richText || !candidate?.richText) return [];
  const changes: { index: number; before: string; after: string }[] = [];
  const source = original.richText.content;
  const target = candidate.richText.content;
  // 选区和整稿修订都保留顶层块的顺序。缺少同一基线时不对不同段落作比较。
  if (source.length !== target.length) return [];
  source.forEach((block, index) => {
    const before = paragraphText(block);
    const after = paragraphText(target[index]!);
    if (before !== after && details(before).join("|") !== details(after).join("|")) {
      changes.push({ index, before, after });
    }
  });
  return changes;
}
