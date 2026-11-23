import { apiGet, apiPostJson } from "@/shared/api/request";

/** 模型角色与作品形式分别建模；图片创作的规划阶段仍可以使用文本模型。 */
export type CreationModelRole = "strategy" | "executor" | "image";
/** 来源由用户明确选择，缺省为托管；失败不会回退到另一来源。 */
export type CreationModelSource = "managed" | "workspace";
/** 当前后端登记的协议，不是供应商在线或可收费生成的证明。 */
export type CreationModelProtocol =
  | "text.openai"
  | "text.anthropic"
  | "image.openai"
  | "image.doubao"
  | "image.gemini"
  | "image.dashscope"
  | "image.minimax"
  | "image.replicate"
  | "image.azure_openai"
  | "image.openrouter"
  | "image.jimeng";

/** 本地配置结论，不能作为生成许可、预算审批或最终发送确认。 */
export type CreationModelSelectionReason =
  | "configured"
  | "defaultMissing"
  | "policyDisabled"
  | "endpointUnavailable"
  | "endpointChanged"
  | "priceUnavailable"
  | "workspaceProfileUnavailable"
  | "protocolUnsupported";

/** 已登记的内部额度价格，不是供应商货币报价；所有金额无损使用十进制字符串。 */
export interface CreationTextPrice {
  schemaVersion: 1;
  inputUnitsPerMillion: string;
  /** 空表示普通输入同价；非空则必须收到缓存计数才能核算。 */
  cachedInputUnitsPerMillion: string | null;
  outputUnitsPerMillion: string;
  /** 单步骤需确认的额度上限，不是本次整稿报价或供应商硬限额。 */
  maximumQuotaUnits: string;
  responseModels: string[];
}

/** 图片内部额度；参考图编辑需要独立的版本 2 上限，不代表供应商实际收费。 */
export interface CreationImagePrice {
  schemaVersion: 1 | 2;
  quotaUnitsPerImage: string;
  referenceQuotaUnitsPerImage?: string | null;
}

export interface CreationModelPreview {
  role: CreationModelRole;
  source: CreationModelSource;
  /** 策略或 Profile 的数据库 ID；禁止使用旧模型列表返回的业务配置键。 */
  configurationId: string | null;
  /** 无损传递 Long，不转换为 JS number；不是冻结的输入版本。 */
  configurationVersion: string | null;
  configurationHash: string | null;
  name: string;
  model: string;
  protocol: CreationModelProtocol | null;
  /** 只表示本地配置齐备，不能据此开启生成或宣称供应商验证成功。 */
  configurationReady: boolean;
  /** 仅表示对应执行路径已接入，不代表供应商已验证或免费。 */
  generationReady: boolean;
  reason: CreationModelSelectionReason;
  dataHandlingNotice: string;
  /** 缺失价格不是免费；存在价格也不能绕过冻结、预算确认和 Job 执行许可。 */
  textPrice: CreationTextPrice | null;
  /** 历史图片策略可能没有价格；缺失价格不能用于新的图片生成。 */
  imagePrice: CreationImagePrice | null;
}

export type CreationModelPreviewPayload = {
  workspaceId: string;
  role: CreationModelRole;
} & ({ source?: "managed"; workspaceProfileId?: never } | { source: "workspace"; workspaceProfileId: string });

export interface CreationWorkspaceModelQuery {
  workspaceId: string;
  role: CreationModelRole;
  /** 页码从 1 开始；服务端物理分页。 */
  page: number;
  /** 每页 1 至 100 条。 */
  pageSize: number;
}

export interface CreationWorkspaceModelPage {
  records: CreationModelPreview[];
  totalCount: number;
}

/**
 * 预检当前空间的明确模型选择。
 * @param payload 空间、角色，以及托管默认或自带配置的数据库 ID。
 * @param signal 可取消只读请求；调用方仍需忽略空间或选择变更后的晚到响应。
 * @returns 不含端点、密钥的本地配置状态；不写库、不预占、不调用模型、不启动任务。
 */
export function previewCreationModel(payload: CreationModelPreviewPayload, signal?: AbortSignal) {
  return apiPostJson<CreationModelPreview>("/ai/creationModel/preview", payload, { signal });
}

/**
 * 分页读取自带模型候选，不读取旧设置页含秘密的编辑详情。
 * @param query 明确空间、角色及分页；不会使用激活账号或隐式默认空间。
 * @param signal 可取消查询；切换空间或角色时调用方需丢弃旧响应。
 * @returns 可供预检引用的数据库 ID 与配置状态，不自动选中或调用任一模型。
 */
export function listCreationWorkspaceModels(query: CreationWorkspaceModelQuery, signal?: AbortSignal) {
  return apiGet<CreationWorkspaceModelPage>("/ai/creationModel/workspaceProfiles", {
    query: { ...query },
    signal,
  });
}

/** 读取用户在当前空间设置的角色默认模型，不回退托管模型，也不返回密钥。 */
export function getDefaultCreationModel(query: { workspaceId: string; role: CreationModelRole }, signal?: AbortSignal) {
  return apiGet<CreationModelPreview>("/ai/creationModel/workspaceDefault", { query, signal });
}
