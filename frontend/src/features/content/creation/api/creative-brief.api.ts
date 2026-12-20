import type { AccountContentDefaults, AccountMediaPreferences, AccountProfileSnapshot } from "@/features/account";
import type { CreationContentType } from "@/entities/content";
import { apiGet, apiPostJson } from "@/shared/api/request";

/** 入口是产品来源，不是执行身份或采用凭证。 */
export type CreationEntry = "creation" | "inspiration";
/** 两种创作模式；通用模式不读取全局激活账号。 */
export type CreationMode = "social" | "general";
/** 四方式只决定主要资料组织。 */
export type CreationMethod = "inspiration" | "replica" | "material" | "independent";
/** 来源种类，不是输出形式限制。 */
export type CreationSourceKind = "inspiration" | "link" | "material" | "text" | "legacyContent";
/** 用户选择的资料用途，不是事实核验或版权许可。 */
export type CreativeSourceRole = "requiredFact" | "referenceCase" | "brandAttachment" | "visualReference";
/** 当前保存仅产生 incomplete；ready 也不能替代执行冻结。 */
export type CreativeBriefStatus = "incomplete" | "ready" | "archived";
/** 服务端计算的有效条件来源。 */
export type CreativeRequirementOrigin = "user" | "account" | "platform" | "default" | "combined";

/** 本次已实现媒体的软偏好；逐字段继承，空字符串明确清空。 */
export interface CreativeMediaPreferences {
  text?: { structure?: string | null; lengthPreference?: string | null; referenceStyle?: string | null } | null;
  /** 本次图片 style 优先于通用 visualStyle；构图独立继承。 */
  image?: { style?: string | null; composition?: string | null } | null;
}

export interface CreativeGalleryPlan {
  title?: string | null;
  caption?: string | null;
  pages?: string[] | null;
}

/** null/省略表示继承，空字符串或空列表明确清空软偏好；mustPreserve 始终合并。 */
export interface CreativeRequirements {
  positioning?: string | null;
  audience?: string | null;
  domain?: string | null;
  languageTag?: string | null;
  writingPersona?: string | null;
  writingStyle?: string | null;
  visualStyle?: string | null;
  tone?: string | null;
  notes?: string | null;
  topics?: string[] | null;
  avoidTerms?: string[] | null;
  mustPreserve?: string[] | null;
  /** 正整数，输入上限 16384，不是平台或供应商支持范围。 */
  widthPx?: number | null;
  heightPx?: number | null;
  /** 输入上限 20，不代表平台允许张数。 */
  imageCount?: number | null;
  galleryPlan?: CreativeGalleryPlan | null;
  /** 图文创作软要求，不表示精确字数、段落保证。 */
  targetWords?: number | null;
  paragraphCount?: number | null;
  articleImageCount?: number | null;
  /** 是否请求来源中的音视频转写；可能产生额外费用。 */
  requestTranscript?: boolean | null;
  mediaPreferences?: CreativeMediaPreferences | null;
}

export type CreativeRequirementField = keyof CreativeRequirements
  | "contentDefaults"
  | "mediaPreferences.text.structure" | "mediaPreferences.text.lengthPreference" | "mediaPreferences.text.referenceStyle"
  | "mediaPreferences.image.style" | "mediaPreferences.image.composition";

/** 历史规范输入可缺少新增媒介覆盖字段。 */
export type NormalizedCreativeRequirements = Required<Omit<CreativeRequirements, "mediaPreferences" | "articleImageCount" | "galleryPlan">>
  & Pick<CreativeRequirements, "mediaPreferences" | "articleImageCount" | "galleryPlan">;

/** 有序来源引用，服务端检查各 kind 允许的字段组合。 */
export interface CreativeSourceInput {
  kind: CreationSourceKind;
  /** 仅文字或上传资料使用；历史来源可空，不隐式补写默认角色。 */
  role?: CreativeSourceRole | null;
  hotspotItemId?: string | null;
  channelItemId?: string | null;
  materialAssetId?: string | null;
  /** 直接上传文件的空间对象 Key，与 materialAssetId 二选一，不接受 URL。 */
  materialStorageKey?: string | null;
  url?: string | null;
  text?: string | null;
  label?: string | null;
  /** 用户选择/输入的方向，不代表服务端临时发散采用成功。 */
  direction?: string | null;
  /** 服务端原采用请求键；读取来源时按本 Brief 归属核对，不是客户端自行证明。 */
  adoptionRequestId?: string | null;
  /** 经原稿审阅后由专用采用 Owner 写入；普通 save 不能创建或改写。 */
  legacyContent?: { contentItemId: string; bodyId: string; sourceHash: string } | null;
}

/** 用户对来源快照中事实冲突的处理；不代表系统已证明事实真实。 */
export interface CreativeFactDecision {
  conflictKey: string;
  selectedSourceOrdinal: number | null;
  resolutionNote: string | null;
  sourceSnapshotId: string;
  sourceSnapshotHash: string;
  briefVersion: string;
}

/** 新用途字段保持可选，兼容已有 Brief 和证据的回显。 */
export type NormalizedCreativeSourceInput = Required<Omit<CreativeSourceInput, "role">>
  & Pick<CreativeSourceInput, "role">;

export interface CreativeBriefInput {
  entry: CreationEntry;
  creationMode: CreationMode;
  creationMethod?: CreationMethod | null;
  contentType?: CreationContentType | null;
  presentationSubtype?: string | null;
  /** 仅 social 允许；没选账号仍可保存 incomplete 草稿。 */
  accountId?: string | null;
  sceneKey?: string | null;
  intent?: string | null;
  requirements?: CreativeRequirements | null;
  sources?: CreativeSourceInput[] | null;
  /** 来源冲突的用户处理结果；只在来源快照审阅后由工作区写入。 */
  factDecisions?: CreativeFactDecision[] | null;
  /** 仅服务端采用写入；AI 方法必须来自已审阅候选，不能客户端自报。 */
  replicaMethod?: CreativeReplicaMethod | null;
}

export interface CreativeReplicaMethod {
  mode: "user" | "skip" | "ai";
  method: string | null;
  sourceSnapshotId: string;
  sourceSnapshotHash: string;
  contextHash: string;
  analysisCandidateId?: string | null;
}

/** 字段完整的服务端规范输入；可空含义仍遵循草稿契约。 */
export interface NormalizedCreativeBriefInput {
  entry: CreationEntry;
  creationMode: CreationMode;
  creationMethod: CreationMethod | null;
  contentType: CreationContentType | null;
  presentationSubtype: string | null;
  accountId: string | null;
  sceneKey: string | null;
  intent: string;
  requirements: NormalizedCreativeRequirements;
  sources: NormalizedCreativeSourceInput[];
  factDecisions: CreativeFactDecision[];
  replicaMethod?: CreativeReplicaMethod | null;
}

export interface CreativeReplicaMethodAdoptPayload {
  workspaceId: string;
  briefId: string;
  expectedVersion: string;
  sourceSnapshotId: string;
  sourceSnapshotHash: string;
  mode: "user" | "skip";
  method: string | null;
}

/**
 * 明确采用用户自己的复刻方法或跳过分析，服务端以来源与 Brief CAS 绑定。
 * @param payload 已查看的来源摘要及方法，不接受客户端伪造的分析状态。
 * @returns 更新后的草稿；不调用收费模型、不授权生成或发送。
 */
export function adoptCreativeReplicaMethod(payload: CreativeReplicaMethodAdoptPayload) {
  return apiPostJson<CreativeBriefSnapshot>("/content/brief/replicaMethod/adopt", payload);
}

/** 原因只表示当前发现的缺口，不是完整语义审核。 */
export type CreativeBriefIssueCode =
  | "methodRequired"
  | "contentTypeRequired"
  | "accountRequired"
  | "intentRequired"
  | "inspirationRequired"
  | "linkRequired"
  | "replicaMethodRequired"
  | "materialRequired"
  | "dimensionsIncomplete"
  | "preservationConflict"
  | "sourceResolutionPending"
  | "factConflictUnresolved"
  | "sourceRevalidationPending"
  | "platformConstraintsPending"
  | "generationPolicyPending"
  | "inputFreezePending"
  | "productionUnimplemented";

export interface CreativeBriefIssue {
  code: CreativeBriefIssueCode;
  message: string;
}

export interface CreativeBriefPreview {
  input: NormalizedCreativeBriefInput;
  /** 采用时的画像，读取已存草稿不会自动更新。 */
  accountProfile: AccountProfileSnapshot | null;
  requirements: {
    effective: NormalizedCreativeRequirements;
    /** 本次逐字段合并后的适用媒体偏好，也是实际生产使用的条件。 */
    mediaPreferences?: AccountMediaPreferences | null;
    /** 当次采用的创作默认值，历史快照可省略。 */
    contentDefaults?: AccountContentDefaults | null | undefined;
    origins: {
      field: CreativeRequirementField;
      origin: CreativeRequirementOrigin;
      protectedValue: boolean;
    }[];
    issues: CreativeBriefIssue[];
  };
  issues: CreativeBriefIssue[];
  /** 仅本地必填/字面冲突检查，不包含模型、预算、来源、平台预检。 */
  inputComplete: boolean;
  generationReady: boolean;
}

export interface CreativeBriefSnapshot {
  briefId: string;
  workspaceId: string;
  /** 头 CAS，不是冻结生成版本；禁止转换为 JS number。 */
  version: string;
  schemaVersion: number;
  status: CreativeBriefStatus;
  /** 明确采用的证据引用；不表示当前文件仍存在、使用权或生成资格已通过。 */
  sourceSnapshotId: string | null;
  preview: CreativeBriefPreview;
}

export interface CreativeBriefPreviewPayload {
  workspaceId: string;
  /** 选账号时必须一起提供；无账号时均不得提供。 */
  expectedIdentityVersion?: number | null;
  expectedProfileVersion?: number | null;
  input: CreativeBriefInput;
}

/** 临时方向、热点或可读订阅灵感，只能提供一种来源身份。 */
export interface CreativeInspirationAdoptPayload {
  workspaceId: string;
  requestId: string;
  sessionId?: string | null;
  /** 订阅候选明确指定 subscription；省略仍按原热点会话处理。 */
  sessionKind?: "hotspot" | "subscription" | null;
  candidateId?: string | null;
  hotspotItemId?: string | null;
  channelItemId?: string | null;
  creationMode: CreationMode;
  accountId?: string | null;
  expectedIdentityVersion?: number | null;
  expectedProfileVersion?: number | null;
  contentType?: CreationContentType | null;
  userAngle?: string | null;
  requirements?: CreativeRequirements | null;
  /** 采用到当前未冻结 Brief；与 expectedVersion 成对提供，原账号/场景/来源由服务端保留。 */
  briefId?: string | null;
  expectedVersion?: string | null;
  /** 创作入口尚无 Brief 时保留账号、场景和辅助资料，正式方向由服务端选中候选构造。 */
  initialInput?: CreativeBriefInput | null;
}

/**
 * 采用本人临时方向、原热点或可读订阅灵感，持久化一个可继续补条件的 Brief。
 * @param payload 明确空间和永久幂等键，重试时必须保持全部输入不变。
 * @returns 已保存 Brief；不启动生成、不收费、不投递平台。
 */
export function adoptCreativeInspiration(payload: CreativeInspirationAdoptPayload) {
  return apiPostJson<CreativeBriefSnapshot>("/content/brief/adoptInspiration", payload);
}

export interface CreativeInspirationAdoptionRecovery {
  observed: boolean;
  briefId: string | null;
}

/**
 * 按原请求键只读核对采用事务；未观察到不能据此换键重试。
 * @param query 明确空间和发送前保存的原请求 UUID。
 * @returns 是否观察到原 Brief；不读取 Redis、不开启新采用。
 */
export function recoverCreativeInspirationAdoption(query: { workspaceId: string; requestId: string }) {
  return apiGet<CreativeInspirationAdoptionRecovery>("/content/brief/adoptInspiration/recover", { query });
}
/** 新建必须有创建请求键；编辑完整替换时必须有 briefId 和头 CAS。 */
export type CreativeBriefSavePayload = CreativeBriefPreviewPayload &
  (
    | { creationRequestId: string; briefId?: never; expectedVersion?: never }
    | { creationRequestId?: never; briefId: string; expectedVersion: string }
  );

/**
 * 保存两入口共用的创作草稿。
 * @param payload 初次请求幂等键或编辑 CAS，以及完整替换的输入。
 * @returns 持久化草稿；不会调用模型、写回长期画像或发送平台。
 */
export function saveCreativeBrief(payload: CreativeBriefSavePayload) {
  return apiPostJson<CreativeBriefSnapshot>("/content/brief/save", payload);
}

/**
 * 读取明确空间的草稿，不使用默认账号。
 * @param query 空间及 Brief ID。
 * @param signal 取消信号，调用方还需处理工作空间切换后的晚到响应。
 * @returns 已存输入和已采用画像；不重新抓取来源或刷新画像。
 */
export function getCreativeBrief(query: { workspaceId: string; briefId: string }, signal?: AbortSignal) {
  return apiGet<CreativeBriefSnapshot>("/content/brief/detail", { query, signal });
}

/**
 * 校验当前来源引用并预览临时要求与账号画像合并。
 * @param payload 输入及明确采用的账号版本。
 * @returns 未完成项和字面冲突；不写库、收费或启动任务。
 */
export function previewCreativeBrief(payload: CreativeBriefPreviewPayload) {
  return apiPostJson<CreativeBriefPreview>("/content/brief/preview", payload);
}

export interface CreativeImageCanvas {
  widthPx: number;
  heightPx: number;
}

export interface CreativeImageCanvases {
  options: CreativeImageCanvas[];
}

/**
 * 只读查询当前托管画布及可选账号场景的已知媒体规格交集。
 * @param query 通用创作仅传空间；社交创作同时传真实账号和场景。
 * @param signal 切换空间、账号或场景时取消旧查询；准备生成仍由服务端重新复核。
 */
export function getCreativeImageCanvases(
  query: { workspaceId: string; accountId?: string; sceneKey?: string },
  signal?: AbortSignal
) {
  return apiGet<CreativeImageCanvases>("/content/brief/imageCanvases", { query, signal });
}
