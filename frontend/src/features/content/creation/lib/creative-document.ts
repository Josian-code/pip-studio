import type { ContentDocument } from "../api/content-revision.api";

/**
 * 比较当前编辑值与 HTTP 正文值，忽略对象字段排列但保留数组、空白及全部证据。
 * 使用原生 JSON replacer 处理已限定的 JSON 文档，不引入通用深比较依赖。
 * 仅用于前端脏状态和保存核对，不能代替服务端原字节 bodyHash 或重复内容指纹。
 */
export function creativeDocumentKey(value: ContentDocument): string {
  return JSON.stringify(value, (_key, item: unknown) => {
    if (item && typeof item === "object" && !Array.isArray(item)) {
      return Object.fromEntries(
        Object.entries(item).sort(([left], [right]) => (left < right ? -1 : left > right ? 1 : 0))
      );
    }
    return item;
  });
}
