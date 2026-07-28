type RewriteDetail = {
  rewrittenCount?: unknown | undefined;
  totalCount?: unknown | undefined;
};

type ReduceAiReview = {
  changeRatio?: unknown | undefined;
  noRewriteNeeded?: unknown | undefined;
  message?: string | undefined;
  standardRewrite?: RewriteDetail | false | null | undefined;
  partialRewrite?: unknown | undefined;
  partialRewriteDetail?: RewriteDetail | null | undefined;
  fastRewrite?: RewriteDetail | null | undefined;
  weakRewrite?: unknown | undefined;
  reduceAiTierLabel?: string | undefined;
};

type ReduceAiResult = {
  draftReview?: ReduceAiReview | null | undefined;
  review?: ReduceAiReview | null | undefined;
} | null;

export function reduceAiUpdateMessage(result: ReduceAiResult): string {
  const review = result?.draftReview || result?.review || {};
  const ratio = Number(review.changeRatio || 0);
  const percent = Number.isFinite(ratio) && ratio > 0 ? Math.max(1, Math.round(ratio * 100)) : 0;
  if (review.noRewriteNeeded) {
    return review.message || "深度检测结果认为当前正文无需修订，内容保持不变。";
  }
  if (review.standardRewrite && !review.partialRewrite) {
    const detail = review.standardRewrite || {};
    const rewritten = Number(detail.rewrittenCount || 0);
    const total = Number(detail.totalCount || 0);
    const suffix = rewritten > 0 && total > 0 ? `已改 ${rewritten}/${total} 个块，` : "";
    const label = review.reduceAiTierLabel || "修订";
    return `${label}修已完成，正文已回填编辑器；${suffix}AI 味评分正在后台深度刷新。`;
  }
  if (review.partialRewrite) {
    const detail = review.partialRewriteDetail || {};
    const rewritten = Number(detail.rewrittenCount || review.fastRewrite?.rewrittenCount || 0);
    const total = Number(detail.totalCount || review.fastRewrite?.totalCount || 0);
    const suffix = rewritten > 0 && total > 0 ? `已改 ${rewritten}/${total} 个块，` : "";
    return `降低 AI 味道已完成，正文已回填编辑器；${suffix}部分块保留原文，AI 味评分正在后台刷新。`;
  }
  if (review.weakRewrite) {
    return "降低 AI 味道已完成，正文已回填编辑器；本轮改动偏轻，AI 味评分正在后台深度刷新。";
  }
  if (percent > 0) {
    return `降低 AI 味道已完成，正文已回填编辑器，改动约 ${percent}%，AI 味评分正在后台深度刷新。`;
  }
  return "降低 AI 味道已完成，正文已回填编辑器，AI 味评分正在后台深度刷新。";
}
