import type { CreationContentType } from "@/entities/content";
import type { CreativeBriefPreview } from "./creative-brief.api";
import type { CreativeSourceScope, CreativeSourceWarningCode } from "./creative-source.api";
import type {
  CreationModelProtocol,
  CreationModelRole,
  CreationModelSource,
  CreationImagePrice,
  CreationTextPrice,
} from "./creation-model.api";
import { apiGet, apiPostJson } from "@/shared/api/request";

/** 只引用已保存的草稿和明确模型来源，不从客户端上传已读证据、画像、价格或 Prompt。 */
export interface CreativeBriefPreparePayload {
  workspaceId: string;
  briefId: string;
  /** 当前草稿头 CAS，不是不可变业务版本号。 */
  expectedVersion: string;
  /** 省略使用 managed；workspace 尚未接入冻结，服务端明确拒绝，不自动回退。 */
  modelSource?: CreationModelSource | null;
  workspaceProfileId?: string | null;
}

export interface CreativeBriefFreezePayload {
  preparation: CreativeBriefPreparePayload;
  /** 必须来自用户已查看的原准备结果；条件变化需重新准备，不静默换摘要重试。 */
  expectedInputHash: string;
  /** 空间/原操作者范围的永久幂等键；重试使用原键与原载荷。 */
  requestId: string;
}

/** 原平台规则的可展示投影；不是当前有效能力，也不包含连接器或授权凭据。 */
export interface CreativeFrozenPlatform {
  platformKey: string;
  platformName: string;
  platformVersion: string;
  sceneKey: string;
  sceneName: string;
  sceneVersion: string;
  presentationSubtype: string | null;
  ruleBundleId: string;
  ruleVersionNo: number;
  ruleHash: string;
  /** 服务端已校验的受限本地 Schema；以结构显示，禁止当成代码执行。 */
  fieldsSchema: Readonly<Record<string, unknown>>;
  fields: {
    key: string;
    label: string;
    source: "content" | "account" | "material" | "user";
    userConfirmationRequired: boolean;
  }[];
  mediaRules: {
    role: string;
    mimeTypes: string[];
    minCount: number;
    maxCount: number;
    /** 字节上限无损使用字符串；null 不表示无限制。 */
    maxBytes: string | null;
    minWidthPx: number | null;
    maxWidthPx: number | null;
    minHeightPx: number | null;
    maxHeightPx: number | null;
  }[];
}

/** 原模型和价格条件，不暴露内部端点，也不代表当前仍可调用。 */
export interface CreativeFrozenModel {
  source: CreationModelSource;
  configurationId: string;
  configurationVersion: string;
  configurationHash: string;
  name: string;
  role: CreationModelRole;
  protocol: CreationModelProtocol;
  model: string;
  /** 字符，不是 token 数。 */
  maxInputCharacters: number;
  maxOutputTokens: number;
  timeoutSeconds: number;
  dataHandlingNotice: string;
  textPrice: CreationTextPrice;
}

export interface CreativeBriefPreparation {
  schemaVersion: number;
  /** v2 必有精确引用；旧 v1 省略，不由前端选择最新版本替代。 */
  productionRef?: { producerKey: string; contractVersion: number };
  workspaceId: string;
  briefId: string;
  /** 首次准备/冻结前的头 CAS，历史读取时不代表当前头。 */
  briefHeadVersion: string;
  input: CreativeBriefPreview["input"];
  accountProfile: CreativeBriefPreview["accountProfile"];
  requirements: CreativeBriefPreview["requirements"];
  source: {
    snapshotId: string;
    snapshotHash: string;
    sourceInputHash: string;
    readerVersion: string;
    scopes: {
      ordinal: number;
      readableScope: CreativeSourceScope;
      warnings: { code: CreativeSourceWarningCode; message: string }[];
    }[];
  } | null;
  platform: CreativeFrozenPlatform | null;
  textSteps: {
    stepKey: string;
    promptVersion: string;
    outputContract: string;
    inputHash: string;
    maximumQuotaUnits: string;
    model: CreativeFrozenModel;
  }[];
  imageSteps: {
    stepKey: string;
    promptVersion: string;
    outputContract: string;
    inputHash: string;
    size: string;
    maximumQuotaUnits: string;
    model: {
      source: "managed";
      configurationId: string;
      configurationVersion: string;
      configurationHash: string;
      name: string;
      role: "image";
      protocol: "image.openai";
      model: string;
      maxInputCharacters: number;
      timeoutSeconds: number;
      dataHandlingNotice: string;
      imagePrice: CreationImagePrice;
    };
  }[];
  /** 全部步骤的最高额度之和，未确认或预占；禁止转成浮点数进行金额运算。 */
  maximumQuotaUnits: string;
  inputHash: string;
  /** 输入投影固定 false；需走 generation.prepare/start，冻结本身不是执行许可。 */
  generationReady: boolean;
}

export interface CreativeBriefVersion {
  versionId: string;
  versionNo: string;
  /** 首次冻结后的历史 CAS，重放可能已过期；继续编辑前应读草稿当前版本。 */
  headVersionAfterFreeze: string;
  preparation: CreativeBriefPreparation;
}

export interface CreativeBriefVersionSummary {
  versionId: string;
  briefId: string;
  versionNo: string;
  briefHeadVersion: string;
  contentType: CreationContentType;
  inputHash: string;
}

export interface CreativeBriefVersionPage {
  records: CreativeBriefVersionSummary[];
  totalCount: number;
}

export interface CreativeBriefVersionListQuery {
  workspaceId: string;
  briefId: string;
  /** 页码从 1 开始。 */
  page: number;
  /** 每页 1 至 50 条，数据库执行分页。 */
  size: number;
}

/**
 * 编译已保存草稿的实际输入与报价。
 * @param payload 原草稿头 CAS 与明确模型来源。
 * @param signal 取消只读请求；调用方需丢弃空间或草稿切换后的晚到结果。
 * @returns 展示条件和完整 inputHash；不写版本、不调用模型、不预占或创建 Job。
 */
export function prepareCreativeBrief(payload: CreativeBriefPreparePayload, signal?: AbortSignal) {
  return apiPostJson<CreativeBriefPreparation>("/content/brief/prepare", payload, { signal });
}

/**
 * 明确冻结已查看的准备输入，保存不可变版本并推进草稿头 CAS。
 * @param payload 原准备请求、查看的摘要与永久幂等键。
 * @returns 新或原冻结版本；重复请求不会刷新模型、画像或来源，不授权生成或发送。
 */
export function freezeCreativeBrief(payload: CreativeBriefFreezePayload) {
  return apiPostJson<CreativeBriefVersion>("/content/brief/freeze", payload);
}

/**
 * 读取原冻结版本，服务端复查当前内容和来源权限，不重建历史输入。
 * @param query 明确空间与不可变版本 ID。
 * @param signal 取消信号，调用方仍需隔离工作空间切换后的晚到响应。
 * @returns 原条件的展示投影，不包含内部 Prompt 或模型端点。
 */
export function getCreativeBriefVersion(query: { workspaceId: string; versionId: string }, signal?: AbortSignal) {
  return apiGet<CreativeBriefVersion>("/content/brief/version", { query, signal });
}

/**
 * 分页读取某草稿的冻结版本目录，只返回轻量定位信息。
 * @param query 明确空间、草稿和分页条件。
 * @param signal 可取消查询。
 * @returns 版本目录；不会批量读取或返回每份 Prompt、正文和画像。
 */
export function listCreativeBriefVersions(query: CreativeBriefVersionListQuery, signal?: AbortSignal) {
  return apiGet<CreativeBriefVersionPage>("/content/brief/version/list", { query: { ...query }, signal });
}
