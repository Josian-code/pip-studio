import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";
import type {
  ContentItemId,
  PublishDeleteCommandPayload,
  PublishConfirmationResponse,
  PublishCoverClearResponse,
  PublishCoverGenerateRequest,
  PublishJobSubmitResponse,
  PublishPackageCreateRequest,
  PublishPackageDetailQuery,
  PublishPackageDetailResponse,
  PublishPackageResponse,
  PublishRecordsPayload,
  PublishSuggestionResponse,
  WechatPublishActionResponse,
} from "../types";

type ForceOptions = {
  force?: boolean | undefined;
};

/**
 * 创建或准备发布包。
 *
 * @param payload 发布包创建参数。
 * @returns 发布包快照，会触发后端发布包状态变化。
 */
export function createPublishPackage(payload: PublishPackageCreateRequest) {
  return apiPostJson<PublishPackageResponse>("/publish/package/prepare", payload);
}

/**
 * 查询发布包详情。
 *
 * @param query 发布包 ID 和 Workspace ID。
 * @returns 发布包、发布尝试、平台草稿和回执详情，不触发后端状态变化。
 */
export function getPublishPackageDetail(query: PublishPackageDetailQuery) {
  return apiGet<PublishPackageDetailResponse>("/publish/package/detail", { query });
}

/**
 * 查询发布确认页数据。
 *
 * @param contentItemId 内容资产 ID。
 * @returns 内容摘要、账号、封面、预览文档和发布包信息，不触发后端状态变化。
 */
export function getPublishConfirmation(contentItemId: ContentItemId) {
  return apiGet<PublishConfirmationResponse>("/publish/package/confirmation", { query: { contentItemId } });
}

/**
 * 查询发布标题候选。
 *
 * @param contentItemId 内容资产 ID。
 * @param force 是否强制重新生成候选。
 * @returns 标题候选和摘要建议，可能触发后端生成或刷新状态。
 */
export function getTitleCandidates(contentItemId: ContentItemId, { force = false }: ForceOptions = {}) {
  return apiGet<PublishSuggestionResponse>("/publish/package/titleCandidates", {
    query: { contentItemId, force: force ? 1 : undefined },
  });
}

/**
 * 查询发布建议。
 *
 * @param contentItemId 内容资产 ID。
 * @param force 是否强制重新生成建议。
 * @returns 标题和摘要建议，可能触发后端生成或刷新状态。
 */
export function getPublishSuggestions(contentItemId: ContentItemId, { force = false }: ForceOptions = {}) {
  return apiGet<PublishSuggestionResponse>("/publish/package/suggestions", {
    query: { contentItemId, force: force ? 1 : undefined },
  });
}

/**
 * 清空发布封面。
 *
 * @param contentItemId 内容资产 ID。
 * @returns 封面清理后的发布状态，会触发后端封面状态变化。
 */
export function clearPublishCover(contentItemId: ContentItemId) {
  return apiPostJson<PublishCoverClearResponse>("/publish/package/coverClear", {}, { query: { contentItemId } });
}

/**
 * 生成发布封面。
 *
 * @param contentItemId 内容资产 ID。
 * @param payload 封面生成参数。
 * @returns 封面生成任务提交结果，会触发后端 Job 或发布包状态变化。
 */
export function generatePublishCover(contentItemId: ContentItemId, payload: PublishCoverGenerateRequest) {
  return apiPostJson<PublishJobSubmitResponse>("/publish/package/coverGenerate", payload, {
    query: { contentItemId },
  });
}

/**
 * 提交微信公众号草稿创建任务。
 *
 * @param contentItemId 内容资产 ID。
 * @param formData 标题、摘要、封面文件和 Command 信息。
 * @returns 微信草稿任务提交结果，会触发发布 Job 和发布尝试状态变化。
 */
export function submitWechatArticleDraft(contentItemId: ContentItemId, formData: FormData) {
  formData.set("contentItemId", String(contentItemId));
  return apiPostForm<WechatPublishActionResponse>("/publish/package/submitDraft", formData);
}

/**
 * 查询当前 Workspace 和当前账号下的发布记录。
 *
 * @returns 发布记录、当前账号和会话摘要，不触发后端状态变化。
 */
export function getPublishRecords() {
  return apiGet<PublishRecordsPayload>("/publish/records/list");
}

/**
 * 按发布记录类型删除本地发布记录。
 *
 * @param kind 发布记录类型，例如 article 或 sticker。
 * @param payload 已确认的 Command 信息。
 * @returns 删除后的发布记录快照，会触发后端删除状态变化。
 */
export function deletePublishRecordsByKind(kind: string, payload: PublishDeleteCommandPayload) {
  return apiPostJson<PublishRecordsPayload>("/publish/records/deleteByKind", {
    kind,
    commandId: payload.commandId,
  });
}

/**
 * 删除单条文章发布记录。
 *
 * @param recordId 文章发布记录对应的文章 ID。
 * @param payload 已确认的 Command 信息。
 * @returns 删除后的发布记录快照，会触发后端删除状态变化。
 */
export function deletePublishRecord(recordId: string | number, payload: PublishDeleteCommandPayload) {
  return apiPostJson<PublishRecordsPayload>("/publish/records/delete", payload, { query: { articleId: recordId } });
}
