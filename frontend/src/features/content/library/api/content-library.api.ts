import { apiGet, apiPostJson } from "@/shared/api/request";
import type {
  ContentItemDetailQuery,
  ContentItemDetailResponse,
  ContentItemListQuery,
  ContentItemListResponse,
  DeleteCommandPayload,
  DraftsPayload,
  WorksFolderStorage,
} from "../types";

/**
 * 查询内容资产列表。
 *
 * @param query 内容类型、状态、分页和 Workspace 查询条件。
 * @returns 内容资产列表，不触发后端状态变化。
 */
export function getContentItemList(query: ContentItemListQuery = {}) {
  return apiGet<ContentItemListResponse>("/content/item/list", { query });
}

/**
 * 查询内容资产详情。
 *
 * @param query 内容资产 ID。
 * @returns 内容正文、平台变体和媒体资产详情，不触发后端状态变化。
 */
export function getContentItemDetail(query: ContentItemDetailQuery) {
  return apiGet<ContentItemDetailResponse>("/content/item/detail", { query });
}

/**
 * 查询当前 Workspace 和当前账号下的内容草稿列表。
 *
 * @returns 草稿列表、当前账号、会话摘要和草稿额度信息，不触发后端状态变化。
 */
export function getDrafts() {
  return apiGet<DraftsPayload>("/content/item/drafts");
}

/**
 * 查询作品库文件夹、收藏和排序状态。
 *
 * @returns 当前 Workspace 的作品库管理状态，不触发后端状态变化。
 */
export function getWorksLibraryWorkspace() {
  return apiGet<WorksFolderStorage>("/content/library/workspace");
}

/**
 * 保存作品库文件夹、收藏和排序状态。
 *
 * @param payload 当前作品库管理状态快照。
 * @returns 后端保存后的作品库管理状态，会触发后端状态变化。
 */
export function saveWorksLibraryWorkspace(payload: WorksFolderStorage) {
  return apiPostJson<WorksFolderStorage>("/content/library/workspace/save", payload);
}

/**
 * 删除单篇文章草稿。
 *
 * @param draftId 需要删除的文章草稿 ID。
 * @param payload 已确认的 Command 信息。
 * @returns 删除后的草稿列表快照，会触发后端删除状态变化。
 */
export function deleteArticleDraft(draftId: string | number, payload: DeleteCommandPayload) {
  return apiPostJson<DraftsPayload>("/content/item/drafts/delete", payload, { query: { articleId: draftId } });
}

/**
 * 删除当前账号下全部文章草稿。
 *
 * @param payload 已确认的 Command 信息。
 * @returns 删除后的草稿列表快照，会触发后端批量删除状态变化。
 */
export function deleteAllArticleDrafts(payload: DeleteCommandPayload) {
  return apiPostJson<DraftsPayload>("/content/item/drafts/deleteAll", payload);
}
