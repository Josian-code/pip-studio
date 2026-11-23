import { apiGet, apiPostJson } from "@/shared/api/request";
import type { RequestOptions } from "@/shared/api/request";

interface ModelApiRecord {
  [key: string]: unknown;
}

export interface ModelProfileTestPayload extends ModelApiRecord {
  apiFormat?: string | undefined;
  apiKey?: string | undefined;
  baseUrl?: string | undefined;
  id?: string | undefined;
  model?: string | undefined;
  name?: string | undefined;
  provider?: string | undefined;
  websiteUrl?: string | undefined;
}

export interface ModelConnectionTestPayload extends ModelApiRecord {
  profile?: ModelProfileTestPayload | undefined;
  profileId?: string | undefined;
  role?: string | undefined;
  type?: string | undefined;
}

export interface ModelProfilePayload extends ModelApiRecord {
  presetKey?: string | undefined;
  active?: boolean | undefined;
  apiFormat?: string | undefined;
  apiKey?: string | undefined;
  apiSecret?: string | undefined;
  baseUrl?: string | undefined;
  executor?: boolean | undefined;
  id?: string | undefined;
  model?: string | undefined;
  name?: string | undefined;
  provider?: string | undefined;
  strategy?: boolean | undefined;
  websiteUrl?: string | undefined;
}

export interface ModelCatalogFetchPayload extends ModelApiRecord {
  apiFormat?: string | undefined;
  apiKey?: string | undefined;
  baseUrl?: string | undefined;
  fullUrl?: boolean | undefined;
  modelsUrl?: string | undefined;
  userAgent?: string | undefined;
}

export interface ModelCatalogItemPayload extends ModelApiRecord {
  id?: string | undefined;
  ownedBy?: string | undefined;
}

export type TextModelProfilePayload = ModelProfilePayload;

export type ImageModelProfilePayload = ModelProfilePayload;

export interface ModelProfileSavePayload extends ModelApiRecord {
  activeImageProfileId?: string | undefined;
  activeLlmProfileId?: string | undefined;
  executorLlmProfileId?: string | undefined;
  imageProfiles?: ImageModelProfilePayload[] | undefined;
  llmProfiles?: TextModelProfilePayload[] | undefined;
  strategyLlmProfileId?: string | undefined;
}

export interface ModelProfileTestResult extends ModelApiRecord {
  id?: string | undefined;
  model?: string | undefined;
  name?: string | undefined;
}

export interface ModelConnectionTestResult extends ModelApiRecord {
  latencyMs?: number | undefined;
  message?: string | undefined;
  modelUsed?: string | undefined;
  ok?: boolean | undefined;
  profile?: ModelProfileTestResult | undefined;
  providerResponse?: string | undefined;
  reply?: string | undefined;
  retryCount?: number | undefined;
  status?: "operational" | "degraded" | "failed" | string | undefined;
}

export interface ModelProfileSaveResult extends ModelApiRecord {
  activeImageProfileId?: string | undefined;
  activeLlmProfileId?: string | undefined;
  executorLlmProfileId?: string | undefined;
  ok?: boolean | undefined;
  strategyLlmProfileId?: string | undefined;
}

export interface ModelProfileListResult extends ModelApiRecord {
  activeImageProfileId?: string | undefined;
  activeLlmProfileId?: string | undefined;
  executorLlmProfileId?: string | undefined;
  imageProfiles?: ImageModelProfilePayload[] | undefined;
  llmProfiles?: TextModelProfilePayload[] | undefined;
  ok?: boolean | undefined;
  strategyLlmProfileId?: string | undefined;
}

/**
 * 查询指定 Workspace 的模型配置列表和当前激活模型。
 * @param workspaceId 可选 Workspace 标识。
 * @returns 文本模型、图片模型和激活配置，不改变后端业务状态。
 */
export function listModelProfiles(workspaceId?: string | number | null) {
  return apiGet<ModelProfileListResult>("/ai/modelProfile/list", { query: { workspaceId } });
}

/**
 * 查询单个模型配置编辑详情。
 * @param type 模型配置类型，文本模型为 llm，图片模型为 image。
 * @param profileId 模型配置 ID。
 * @param workspaceId 可选 Workspace 标识。
 * @returns 模型配置编辑详情，包含编辑弹框需要的完整密钥字段。
 */
export function getModelProfileDetail(
  type: "llm" | "image",
  profileId: string,
  workspaceId?: string | number | null
) {
  return apiGet<ModelProfilePayload>("/ai/modelProfile/detail", { query: { profileId, type, workspaceId } });
}

/**
 * 测试模型配置和供应商连接是否可用。
 * @param payload 模型配置、角色和测试类型。
 * @param options 请求选项，可用于控制超时或静默策略。
 * @returns 连接测试结果，会触发一次后端模型连通性调用。
 */
export function testModelConnection(payload: ModelConnectionTestPayload, options: RequestOptions = {}) {
  return apiPostJson<ModelConnectionTestResult>("/ai/modelProfile/test", payload, options);
}

/**
 * 查询第三方模型列表。
 * @param payload 请求地址、API Key、API 格式和可选模型列表 URL。
 * @param options 请求选项，可用于控制超时。
 * @returns 可选模型 ID 列表，不保存后端业务事实。
 */
export function fetchModelCatalog(payload: ModelCatalogFetchPayload, options: RequestOptions = {}) {
  return apiPostJson<ModelCatalogItemPayload[]>("/ai/modelProfile/models", payload, options);
}

/**
 * 保存 Workspace 模型配置和激活模型选择。
 * @param payload 文本模型、图片模型和激活配置。
 * @returns 保存后的激活模型信息，会更新后端模型配置事实。
 */
export function saveModelProfiles(payload: ModelProfileSavePayload) {
  return apiPostJson<ModelProfileSaveResult>("/ai/modelProfile/save", payload);
}
