import type {
  CreativeBriefSnapshot,
  CreativeFactDecision,
  NormalizedCreativeSourceInput,
} from "./creative-brief.api";
import { apiGet, apiPostJson } from "@/shared/api/request";

/** 实际读取范围，既不是事实保证，也不限制目标内容形式。 */
export type CreativeSourceScope =
  | "userText"
  | "documentText"
  | "extractedText"
  | "summary"
  | "title"
  | "mediaReference"
  | "unavailable";

/** 来源读取缺口，不得据此静默切换模型、生成形式或发送账号。 */
export type CreativeSourceWarningCode =
  | "excerptOnly"
  | "completenessUnverified"
  | "visualNotInterpreted"
  | "mediaNotRead"
  | "rightsUnverified"
  | "unsupportedFormat"
  | "tooLarge"
  | "unreadable"
  | "urlBlocked"
  | "empty";

export interface CreativeSourceResolvePayload {
  workspaceId: string;
  briefId: string;
  /** 已保存草稿的头 CAS 版本。 */
  briefVersion: string;
  /** 重放用原键；用户明确重新读取时使用新键。 */
  requestId: string;
}

export interface CreativeSourceAdoptPayload {
  workspaceId: string;
  /** 必须是来源快照的原 Brief，不能挪用另一草稿的读取结果。 */
  briefId: string;
  /** 当前头 CAS；采用成功后使用返回的新版本继续编辑。 */
  expectedVersion: string;
  snapshotId: string;
  /** 用户查看的实际证据摘要；仅绑定证据，不是版权或生成授权。 */
  snapshotHash: string;
  /** 每项决策必须绑定同一来源快照和当前 Brief 版本。 */
  factDecisions?: CreativeFactDecision[];
}

export interface CreativeSourceResolution {
  jobId: string;
  /** completed 仅表示读取证据落存，不代表所有来源可读。 */
  status: "queued" | "running" | "completed" | "failed" | "canceled";
  briefId: string;
  briefVersion: string;
  snapshotId: string | null;
  snapshotHash: string | null;
  errorCode: string;
  message: string;
}

export interface CreativeSourceEvidence {
  ordinal: number;
  input: NormalizedCreativeSourceInput;
  title: string;
  /** 只用于归因，空字符串表示没有可用地址，不是服务器出网许可。 */
  sourceUrl: string;
  sourceType: string;
  readableScope: CreativeSourceScope;
  /** 解析文本中的 UTF-16 偏移；text 不得通过 v-html 执行。 */
  fragments: { start: number; end: number; text: string }[];
  material: {
    assetId: string | null;
    assetVersion: string | null;
    /** 独立图片快照 Key，文本为空；资源读取仍要求素材权限。 */
    storageKey: string | null;
    fileName: string;
    contentType: string;
    sizeBytes: string;
    checksum: string;
    widthPx: number | null;
    heightPx: number | null;
  } | null;
  warnings: { code: CreativeSourceWarningCode; message: string }[];
  contentHash: string;
  observedAt: string;
  /** 只读的已采用 AI 方向，不是来源事实或参考链接的读取证明。 */
  adoptedDirection?: {
    requestId: string;
    sessionId: string | null;
    candidateId: string | null;
    angleTitle: string | null;
    coreViewpoint: string | null;
    audienceHint: string | null;
    approach: string | null;
    outline: string[];
    referenceLinks: string[];
    riskNotes: string[];
    adoptedAngle: string;
  } | null;
}

export interface CreativeSourceSnapshot {
  snapshotId: string;
  workspaceId: string;
  briefId: string;
  briefVersion: string;
  jobId: string;
  sourceInputHash: string;
  /** 来源证据摘要，不是整个生成 BriefVersion 的摘要。 */
  snapshotHash: string;
  readerVersion: string;
  sources: CreativeSourceEvidence[];
  /** 从实际读取文本抽取的事实候选，不代表事实真实性。 */
  facts: CreativeSourceFact[];
  /** 必须由用户选择来源版本或填写说明的冲突。 */
  conflicts: CreativeSourceConflict[];
}

export interface CreativeSourceFact {
  sourceOrdinal: number;
  factType: string;
  factKey: string;
  value: string;
  normalizedValue: string;
  start: number;
  end: number;
  evidenceText: string;
}

export interface CreativeSourceConflict {
  conflictKey: string;
  factType: string;
  factKey: string;
  alternatives: {
    sourceOrdinal: number;
    value: string;
    start: number;
    end: number;
    evidenceText: string;
  }[];
}

/**
 * 为已保存草稿提交来源读取，不直接从浏览器提交可伪造的已读证据。
 * @param payload 明确空间、原草稿版本和幂等键。
 * @returns 原或新 Job；后台只读资料，不调用付费模型或发布。
 */
export function resolveCreativeSources(payload: CreativeSourceResolvePayload) {
  return apiPostJson<CreativeSourceResolution>("/content/source/resolve", payload);
}

/**
 * 把明确选中的证据绑定到原草稿，成功采用不刷新画像、不重新读取或自动生成。
 * @param payload 草稿 CAS、快照 ID 和用户查看的摘要。
 * @returns 更新后的草稿；紧邻成功版本可重放，更晚的编辑冲突应重新读取，不自动重试覆盖。
 */
export function adoptCreativeSources(payload: CreativeSourceAdoptPayload) {
  return apiPostJson<CreativeBriefSnapshot>("/content/source/adopt", payload);
}

/**
 * 查询本人来源读取任务，不重新抓取或重试。
 * @param query 明确空间及来源 Job。
 * @param signal 请求取消信号，调用方仍需防止切换空间后的旧响应覆盖。
 * @returns 当前 Job 状态及已落存快照定位。
 */
export function getCreativeSourceResolution(query: { workspaceId: string; jobId: string }, signal?: AbortSignal) {
  return apiGet<CreativeSourceResolution>("/content/source/resolution", { query, signal });
}

/**
 * 读取不可变证据；服务端复查原来源权限，不刷新正文。
 * @param query 明确空间与快照 ID。
 * @param signal 请求取消信号。
 * @returns 有界片段、图片文件引用、实际可读范围及缺口。
 */
export function getCreativeSourceSnapshot(query: { workspaceId: string; snapshotId: string }, signal?: AbortSignal) {
  return apiGet<CreativeSourceSnapshot>("/content/source/snapshot", { query, signal });
}
