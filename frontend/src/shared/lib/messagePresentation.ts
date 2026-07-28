const DEFAULT_ERROR_MESSAGE = "系统处理失败，请稍后重试";
const DEFAULT_COMPACT_LIMIT = 120;
const MAX_DETAIL_LINES = 12;

export interface UserMessagePresentation {
  details: string[];
  omittedDetailCount: number;
  summary: string;
}

function cleanLine(value: string): string {
  return value.replace(/\s+/g, " ").trim();
}

function isTechnicalLine(value: string): boolean {
  const line = value.trim();
  return (
    /^(?:at\s+|caused by:|suppressed:)/i.test(line) ||
    /^(?:java|javax|jakarta|org\.springframework|org\.apache|com\.pip\.)[\w.$]*(?:exception|error)?(?::|$)/i.test(line) ||
    /^(?:<!doctype|<html|<head|<body|\{|\[)\s*/i.test(line)
  );
}

/**
 * 将后端或运行时消息拆成用户可读摘要和可选业务详情。
 * 技术堆栈、HTML 与原始 JSON 不进入界面。
 */
export function presentUserMessage(content: unknown): UserMessagePresentation {
  const rawLines = String(content || "")
    .split(/\r?\n+/)
    .map(cleanLine)
    .filter(Boolean);
  const userLines = rawLines.filter((line) => !isTechnicalLine(line));

  if (!userLines.length) {
    return {
      details: [],
      omittedDetailCount: 0,
      summary: rawLines.length ? DEFAULT_ERROR_MESSAGE : "",
    };
  }

  const details = userLines.slice(1, MAX_DETAIL_LINES + 1);
  return {
    details,
    omittedDetailCount: Math.max(0, userLines.length - details.length - 1),
    summary: userLines[0] || "",
  };
}

/**
 * 生成全局短消息。最多合并两条业务信息，避免多行异常撑高弹窗。
 */
export function compactUserMessage(content: unknown, limit = DEFAULT_COMPACT_LIMIT): string {
  const presentation = presentUserMessage(content);
  if (!presentation.summary) return "";

  const visibleDetails = presentation.details.slice(0, 1);
  const hiddenCount =
    Math.max(0, presentation.details.length - visibleDetails.length) +
    presentation.omittedDetailCount;
  const suffix = hiddenCount > 0 ? `（另有 ${hiddenCount} 项）` : "";
  const text = [presentation.summary, ...visibleDetails].join("；") + suffix;

  if (text.length <= limit) return text;
  return `${text.slice(0, limit).trimEnd()}...`;
}
