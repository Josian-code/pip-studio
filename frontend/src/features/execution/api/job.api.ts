import { apiGet } from "@/shared/api/request";
import type { JobDetailQuery, JobDetailResponse } from "../types";

/**
 * 查询指定 Workspace 下的 Job 事实详情。
 * @param query Workspace 标识和 Job 标识。
 * @returns Job、事件和产物详情，不改变后端业务状态。
 */
export function getJobDetail(query: JobDetailQuery, signal?: AbortSignal) {
  return apiGet<JobDetailResponse>("/execution/job/fact/detail", { query, signal });
}
