import { apiGet } from "@/shared/api/request";

export interface LegacyCreationJobSummary {
  jobId: string;
  status: string;
  legacyArticleId: string | null;
}

export interface LegacyCreationRecovery {
  commandId: string | null;
  commandType: string | null;
  commandStatus: string | null;
  jobs: LegacyCreationJobSummary[];
  hasMoreJobs: boolean;
  stickerPlan: {
    contentItemId: string | null;
    contentCandidatesAtLeast: number;
    usageRecordsAtLeast: number;
    executionPhase: "executing" | "completed" | "untracked";
  } | null;
  stickerImage: {
    usageRecordsAtLeast: number;
    executionPhase: "executing" | "completed" | "untracked";
  } | null;
}

export interface LegacyCreationRecoveryQuery {
  workspaceId: string;
  commandId?: string | undefined;
  jobId?: string | undefined;
}

/**
 * 只读核对原操作者的旧创作 Command/Job 及贴图规划、生图用量摘要。
 * @param query 明确的空间和至少一个原任务键。
 * @param signal 切换空间或离开页面时取消在途查询。
 * @returns 脱敏状态，不创建 Job 或修改作品。
 */
export function recoverLegacyCreation(query: LegacyCreationRecoveryQuery, signal?: AbortSignal) {
  return apiGet<LegacyCreationRecovery>("/execution/legacy-creation/recovery", { query: { ...query }, signal });
}

/** 定位原操作者在明确空间的旧文章资产；失败时不推断新作品或重新生成。 */
export function resolveLegacyArticleReview(workspaceId: string, articleId: string, signal?: AbortSignal) {
  return apiGet<{ contentItemId: string }>("/content/revision/legacy/article-review", {
    query: { workspaceId, articleId },
    signal,
  });
}
