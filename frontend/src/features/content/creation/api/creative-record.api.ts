import { apiGet, apiPostJson } from "@/shared/api/request";

/** 最近创作删除使用独立的高风险确认类型。 */
export const CREATIVE_RECORD_DELETE_COMMAND = "content.delete_creation_record";

export interface CreativeRecordDeletePayload {
  workspaceId: string;
  kind: CreativeRecordKind;
  recordId: string;
  briefId: string;
  expectedUpdatedAt: string;
  commandId: string;
}

/** 删除已确认的作品或草稿头；保留历史版本和发布引用，失败时原记录仍可查询。 */
export function deleteCreativeRecord(payload: CreativeRecordDeletePayload) {
  return apiPostJson<void>("/content/creation/records/delete", payload);
}

/** 最近保存目录的事实种类；作品和创作条件分别查询。 */
export type CreativeRecordKind = "work" | "brief";

export interface CreativeRecord {
  recordId: string;
  briefId: string;
  contentItemId: string | null;
  commandId?: string | null;
  label: string;
  contentType: string | null;
  creationMode: "social" | "general" | null;
  creationMethod: "inspiration" | "replica" | "material" | "independent" | null;
  briefStatus: "incomplete" | "ready" | "archived" | null;
  hasWorkingBody: boolean;
  hasFrozenBody: boolean;
  updatedAt: string;
}

export interface CreativeRecordPage {
  kind: CreativeRecordKind;
  records: CreativeRecord[];
  hasMore: boolean;
  nextUpdatedAt: string | null;
  nextRecordId: string | null;
}

export interface CreativeRecordQuery {
  workspaceId: string;
  kind: CreativeRecordKind;
  limit?: number;
  beforeUpdatedAt?: string;
  beforeRecordId?: string;
  /** 启动器只展示已实际提交生成任务的作品，不展示自动保存的条件。 */
  generatedOnly?: boolean;
}

/**
 * 查询最近保存的作品或创作条件目录。
 * @param query 明确空间、目录种类和可选游标。
 * @param signal 请求取消；调用方负责处理工作空间切换后的晚到响应。
 * @returns 轻量目录行和下一页游标，不读取正文、画像或执行状态。
 */
export function listCreativeRecords(query: CreativeRecordQuery, signal?: AbortSignal) {
  return apiGet<CreativeRecordPage>(query.generatedOnly ? "/content/creation/recent" : "/content/creation/records", {
    query: {
      workspaceId: query.workspaceId,
      kind: query.kind,
      limit: query.limit,
      beforeUpdatedAt: query.beforeUpdatedAt,
      beforeRecordId: query.beforeRecordId,
    },
    signal,
  });
}
