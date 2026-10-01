import type { PublishRecommendationScan } from "../api/publish-capability.api";

/** 只解释本次覆盖范围；空结果不被理解为所有平台均不支持。 */
export function recommendationNotice(count: number, scan: PublishRecommendationScan | null) {
  if (!scan) return "";
  const partial = scan.candidateTruncated || scan.capabilityTruncated || scan.platformTruncated
    || scan.sceneTruncated || scan.snapshotChanged;
  if (partial) return count > 0
    ? "推荐仅检查了部分账号，可继续搜索。"
    : "暂未找到，部分账号尚未完成检查，可手动搜索。";
  return count > 0 ? "" : "本次候选没有合适目标，可手动搜索其他账号。";
}
