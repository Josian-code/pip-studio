import type { CreationContentType, RichTextDocument } from "@/entities/content";
import type { CreativeCandidateProvenance } from "./creative-generation.api";
import type { ImmutableImage } from "@/features/material";
import { apiGet, apiPostJson } from "@/shared/api/request";

/** candidate 是独立生成结果；superseded 是采用时保留的旧工作行，均不可原位编辑。 */
export type ContentRevisionStatus = "working" | "frozen" | "candidate" | "superseded";

/** 不可变图片证据，大小和尺寸有界；写入与冻结前由服务端核对素材 Owner。 */
export interface ContentImageEvidence {
  schemaVersion: 1;
  contentType: "image/jpeg" | "image/png";
  sizeBytes: number;
  width: number;
  height: number;
  checksum: string;
}

/** 正文首次出现顺序的 inline 引用在前，中立封面 cover 最多一个且放最后。 */
export interface ContentMediaRef {
  assetId: string;
  role: "inline" | "cover" | "gallery";
  image: ContentImageEvidence;
}

/** 中立正文，不能直接用 v-html 渲染；图片组有独立的原图顺序。 */
interface ContentDocumentFields {
  contentType: CreationContentType;
  /** 图文接受 null/richArticle，图片接受 null/imageGallery。 */
  presentationSubtype: string | null;
  title: string;
  summary: string;
  /** v1/v2 必须为空，v3 插图/封面或 v4 有序图片组最多 20 项。 */
  media: ContentMediaRef[];
  /** 实际独立规划结果随正文版本保存；包含创作思路、正文节、组件和配图计划。 */
  contentPlan?: Record<string, unknown> | null;
}

/** 格式版本分离；版本 2 不再把 HTML 或富文本投影冒充原样 Markdown。 */
export type ContentDocument = ContentDocumentFields &
  (
    | { schemaVersion: 1; contentType: "article"; markdown: string; richText?: never }
    | { schemaVersion: 2; contentType: "article"; markdown: ""; richText: RichTextDocument }
    | { schemaVersion: 3; contentType: "article"; markdown: ""; richText: RichTextDocument }
    | { schemaVersion: 4; contentType: "image"; markdown: ""; richText?: never }
  );

export interface ContentRevision {
  contentItemId: string;
  contentBodyId: string;
  workspaceId: string;
  /** 服务端作品头的原社交创作账号；通用创作为空，发布前仍须复核当前能力。 */
  creationAccountId: string | null;
  /** 创建作品时选定的原场景；历史与通用创作可空，不代表当前仍可交付。 */
  creationSceneKey: string | null;
  /** 服务端 integer 业务版本号，不是 CAS。 */
  versionNo: number;
  bodyVersion: string;
  status: ContentRevisionStatus;
  /** 原样正文 JSON SHA-256，不是重复内容检测指纹。 */
  bodyHash: string;
  briefVersionId: string | null;
  baseBodyId: string | null;
  /** 首次冻结前的历史头 CAS，不能当成当前版本继续编辑。 */
  frozenFromItemVersion: string | null;
  document: ContentDocument;
  /** 仅原生成候选非空；采用/复制后的工作行通过 baseBodyId 追溯。 */
  generation: CreativeCandidateProvenance | null;
}

export interface ContentRevisionWorkspace {
  contentItemId: string;
  workspaceId: string;
  /** 当前作品头 CAS，所有 Long 值必须保持字符串。 */
  version: string;
  briefId: string;
  contentType: CreationContentType;
  presentationSubtype: string | null;
  /** 复制和普通编辑继承；不代表跨作品去重或同平台账号占用已经完成。 */
  distributionIdentity: string;
  working: ContentRevision | null;
  frozenBodyId: string | null;
}

/** 只读本地文字体检，始终绑定已保存工作行和双 CAS；不代表 AI 检测或事实审核。 */
export interface ContentQualityReport {
  workspaceId: string;
  contentItemId: string;
  contentBodyId: string;
  itemVersion: string;
  bodyVersion: string;
  bodyHash: string;
  analyzedCharacters: number;
  truncated: boolean;
  findings: { issue: string; action: string }[];
}

export type ContentRevisionSummary = Pick<
  ContentRevision,
  | "contentBodyId"
  | "contentItemId"
  | "versionNo"
  | "bodyVersion"
  | "status"
  | "bodyHash"
  | "briefVersionId"
  | "baseBodyId"
> & { title: string; updatedAt?: string };

export interface ContentRevisionPage {
  records: ContentRevisionSummary[];
  totalCount: number;
}

export interface ContentRevisionCreatePayload {
  workspaceId: string;
  briefId: string;
  expectedBriefVersion: string;
  /** 永久创建幂等键；重试必须保留原键和原请求。 */
  requestId: string;
  document: ContentDocument;
}

/** 精确历史正文；html 是不可信转换输入，禁止直接 v-html 或加载其中的媒体。 */
export interface LegacyContentSnapshot {
  workspaceId: string;
  contentItemId: string;
  contentBodyId: string;
  versionNo: number | null;
  contentType: "article" | "image";
  contentFormat: string | null;
  sourceHash: string;
  title: string;
  summary: string;
  markdown: string;
  html: string;
  caption: string;
  tagsJson: string;
  /** 原载荷位置，不用素材创建时间推断图片组顺序。 */
  images: LegacyContentImage[];
  /** 后端从精确原稿生成的待审阅正文；原图只有位置标记，不能直接渲染。 */
  conversionHtml: string;
  /** 历史文章封面独立于正文插图，不能把文件名/摘要当作可用字节。 */
  cover: LegacyContentImage | null;
}

export interface LegacyContentImage {
  position: number;
  assetId: string | null;
  sourceHash: string;
  fileName: string;
  issue: string;
}

export interface LegacyContentImageArchivePayload {
  workspaceId: string;
  sourceContentItemId: string;
  sourceBodyId: string;
  expectedSourceHash: string;
  position: number;
  expectedImageHash: string;
  requestId: string;
  /** 省略保持原插图/图片组协议；cover 只选择服务端原文章封面。 */
  mediaRole?: "cover";
}

/** 采用用户审阅后的转换稿，原快照摘要与永久键必须保持不变。 */
export interface LegacyContentAdoptPayload {
  workspaceId: string;
  sourceContentItemId: string;
  sourceBodyId: string;
  expectedSourceHash: string;
  requestId: string;
  document: ContentDocument;
}

export interface ContentRevisionSavePayload {
  workspaceId: string;
  contentItemId: string;
  expectedVersion: string;
  contentBodyId: string;
  expectedBodyVersion: string;
  document: ContentDocument;
}

export interface ContentRevisionFreezePayload {
  workspaceId: string;
  contentItemId: string;
  expectedVersion: string;
  contentBodyId: string;
  expectedBodyVersion: string;
  /** 用户查看的工作行摘要，不能静默改成新摘要重试。 */
  expectedBodyHash: string;
}

/** 明确转换后的原双 CAS/hash；原工作行保留为 superseded，不原位覆盖。 */
export interface ContentRevisionConvertPayload extends ContentRevisionSavePayload {
  expectedBodyHash: string;
  document: Extract<ContentDocument, { schemaVersion: 2 | 3 }>;
}

export interface ContentRevisionReopenPayload {
  workspaceId: string;
  contentItemId: string;
  expectedVersion: string;
  sourceBodyId: string;
}

export interface ContentRevisionCopyPayload {
  workspaceId: string;
  sourceBodyId: string;
  /** 与创建共享空间/原操作者范围的永久幂等键。 */
  requestId: string;
}

/** 另存本地稿，不要求原工作稿仍是当前版本，也不改变原作品；分发身份由服务端继承。 */
export interface ContentRevisionCopyDraftPayload {
  workspaceId: string;
  sourceContentItemId: string;
  requestId: string;
  document: ContentDocument;
}

export interface ContentRevisionAdoptPayload {
  workspaceId: string;
  contentItemId: string;
  /** 读取候选后的当前作品头 CAS，不是原生成基线 CAS。 */
  expectedVersion: string;
  candidateBodyId: string;
  /** 用户查看的候选 SHA-256。 */
  expectedBodyHash: string;
}

export interface ContentRevisionListQuery {
  historyOnly?: boolean;
  workspaceId: string;
  contentItemId: string;
  /** 页码从 1 开始。 */
  page: number;
  /** 每页 1 至 50 条。 */
  size: number;
}

/**
 * 根据明确 Brief 创建作品和初始工作稿，不调用模型或创建 Job。
 * @param payload 原 Brief CAS、完整正文和永久请求键。
 * @returns 原或新作品的当前状态，重放不覆盖更晚编辑。
 */
export function createContentRevision(payload: ContentRevisionCreatePayload) {
  return apiPostJson<ContentRevisionWorkspace>("/content/revision/create", payload);
}

/**
 * 双 CAS 完整替换当前工作稿。
 * @param payload 原作品头/正文行 CAS 和完整正文。
 * @returns 当前编辑状态；冲突时须重读并保留本地未保存输入，不能自动用新 CAS 覆盖。
 */
export function saveContentRevision(payload: ContentRevisionSavePayload) {
  return apiPostJson<ContentRevisionWorkspace>("/content/revision/save", payload);
}

/**
 * 将用户明确选择的本地正文另存为新作品，不覆盖原服务器工作稿。
 * @param payload 原作品、完整本地稿及永久键，重试不能重建正文或换键。
 * @returns 原或新副本的当前状态，继承原分发身份；恢复可复用 copyRequestId 定位。
 */
export function copyContentDraft(payload: ContentRevisionCopyDraftPayload) {
  return apiPostJson<ContentRevisionWorkspace>("/content/revision/copyDraft", payload);
}

/**
 * 明确确认转换预览后创建结构化工作稿，不调用模型或平台。
 * @param payload 原双 CAS/hash 与已查看的版本 2/3 正文；2→3 保持文字完全一致，清单为空。
 * @returns 新工作行及头 CAS；紧邻原请求可重放，不能自动以新 CAS 覆盖。
 */
export function convertContentRevision(payload: ContentRevisionConvertPayload) {
  return apiPostJson<ContentRevisionWorkspace>("/content/revision/convert", payload);
}

/**
 * 冻结已查看的正文和不可变图片证据，不代表对象永远可用、费用确认或发送许可。
 * @param payload 首次冻结的原指针、两个 CAS 和正文摘要；重试保留原请求。
 * @returns 原冻结正文，继续编辑前需读取当前作品状态。
 */
export function freezeContentRevision(payload: ContentRevisionFreezePayload) {
  return apiPostJson<ContentRevision>("/content/revision/freeze", payload);
}

/**
 * 从本作品历史冻结行新建工作稿，不解冻原行。
 * @param payload 当前头 CAS 与历史正文 ID。
 * @returns 新工作稿；已有未处理工作稿时拒绝覆盖，紧邻原请求可重放。
 */
export function reopenContentRevision(payload: ContentRevisionReopenPayload) {
  return apiPostJson<ContentRevisionWorkspace>("/content/revision/reopen", payload);
}

/**
 * 复制本空间冻结正文或生成候选，新作品继承分发身份并持久化复制关系。
 * @param payload 原正文 ID 与永久请求键。
 * @returns 原或新副本当前状态；不产生新的同平台发送资格。
 */
export function copyContentRevision(payload: ContentRevisionCopyPayload) {
  return apiPostJson<ContentRevisionWorkspace>("/content/revision/copy", payload);
}

/**
 * 采用已查看候选为新工作行，原候选和旧工作行都保留历史。
 * @param payload 当前头 CAS、候选 ID 与已查看摘要。
 * @returns 新工作稿；生成期间原工作内容已变则冲突，不能自动覆盖，可另行复制候选。
 */
export function adoptContentRevision(payload: ContentRevisionAdoptPayload) {
  return apiPostJson<ContentRevisionWorkspace>("/content/revision/adopt", payload);
}

/**
 * 读取作品头和精确工作指针，不自动创建工作稿。
 * @param query 明确空间与作品 ID。
 * @param signal 可取消查询，调用方仍须丢弃空间或作品切换后的晚到结果。
 * @returns 当前编辑状态，不批量返回全部历史正文。
 */
export function getContentRevisionWorkspace(
  query: { workspaceId: string; contentItemId: string },
  signal?: AbortSignal
) {
  return apiGet<ContentRevisionWorkspace>("/content/revision/workspace", { query, signal });
}

/** 只对原工作稿做本地规则检查；服务端拒绝版本变化，不返回完整正文或写回候选。 */
export function getContentQualityReport(
  query: {
    workspaceId: string;
    contentItemId: string;
    contentBodyId: string;
    itemVersion: string;
    bodyVersion: string;
    bodyHash: string;
  },
  signal?: AbortSignal
) {
  return apiGet<ContentQualityReport>("/content/revision/quality-report", { query, signal });
}

/**
 * 读取精确正文行，后端检查归属、格式和原摘要。
 * @param query 明确空间与正文 ID。
 * @param signal 可取消查询。
 * @returns 未渲染的原正文，不含原 Prompt、平台模板或凭据。
 */
export function getContentRevision(query: { workspaceId: string; contentBodyId: string }, signal?: AbortSignal) {
  return apiGet<ContentRevision>("/content/revision/detail", { query, signal });
}

/**
 * 物理分页读取正文版本目录。
 * @param query 明确作品与有界页码、条数。
 * @param signal 可取消查询。
 * @returns 轻量目录，不加载大正文；目录状态不等于平台发送资格。
 */
export function listContentRevisions(query: ContentRevisionListQuery, signal?: AbortSignal) {
  return apiGet<ContentRevisionPage>("/content/revision/list", { query: { ...query }, signal });
}

/**
 * 读取旧作品快照；首次未指定正文时定位当前主正文，采用时仍提交返回的精确 ID。
 * @param query 明确空间、旧作品和可选的历史正文 ID。
 * @param signal 可取消读取；宿主仍须丢弃空间切换后的晚到结果。
 * @returns 未渲染历史正文及摘要，不含旧平台 payload 或 Prompt。
 */
export function getLegacyContentSnapshot(
  query: { workspaceId: string; contentItemId: string; contentBodyId?: string },
  signal?: AbortSignal
) {
  return apiGet<LegacyContentSnapshot>("/content/revision/legacy/preview", { query, signal });
}

/**
 * 将明确审阅的转换稿采用到统一工作区，保留原作品和迁移证据。
 * @param payload 原快照摘要、完整转换稿及永久请求键。
 * @returns 新或原工作稿；超时后使用现有 recoverCreativeRequests 的 itemRequestId 只读找回。
 */
export function adoptLegacyContent(payload: LegacyContentAdoptPayload) {
  return apiPostJson<ContentRevisionWorkspace>("/content/revision/legacy/adopt", payload);
}

/**
 * 归档原图片组中明确位置的原件；只读本空间对象，不自动保存作品。
 * @param payload 已查看的正文/图片摘要、位置和永久 UUID。
 * @returns 原或新不可变原图；超时后只能按原键读取恢复。
 */
export function archiveLegacyContentImage(payload: LegacyContentImageArchivePayload) {
  return apiPostJson<ImmutableImage>("/content/revision/legacy/image/archive", payload);
}

/**
 * 只读恢复原图片归档，不创建新对象或重发归档请求。
 * @param query 原请求所有定位和摘要，不替换为最新图片。
 * @param signal 可取消读取，调用方仍丢弃空间切换后结果。
 * @returns 已提交不可变原图；未找到不证明原请求失败。
 */
export function recoverLegacyContentImage(query: LegacyContentImageArchivePayload, signal?: AbortSignal) {
  return apiGet<ImmutableImage>("/content/revision/legacy/image/recovery", { query: { ...query }, signal });
}
