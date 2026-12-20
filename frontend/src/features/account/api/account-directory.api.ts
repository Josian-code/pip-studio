import { apiGet } from "@/shared/api/request";

/** 目录及账号分页共用响应外壳，已由 request 解包 BaseResult。 */
export interface AccountDirectoryPage<T> {
  records: T[];
  totalCount: number;
}

/** 已记录账号的有界摘要；不包含完整画像、凭据引用或发送资格结论。 */
export interface PlatformAccountSummary {
  /** bigint 在新接口中固定以字符串传输。 */
  id: string;
  workspaceId: string;
  platformKey: string;
  platformName: string;
  catalogAvailable: boolean;
  name: string | null;
  /** 运营账号头像，与平台目录的 Logo 独立。 */
  avatarUrl?: string | null | undefined;
  externalIdentityHint: string;
  /** configured 仅代表已填凭据，不是授权验证通过。 */
  authStatus: string;
  /** 旧空间默认账号偏好，不表示账号是否可用或连接是否有效。 */
  active: boolean;
  topicPreview: string[];
  topicCount: number;
  audienceSummary: string;
  writingStyleSummary: string;
  configuredProfileDimensions: number;
  profileDimensionCount: number;
  defaultTheme: string;
  profileVersion?: number;
  profileSource?: string | null;
  positioningSummary?: string;
  displayName?: string | null | undefined;
  accountStatus?: string | undefined;
  workspaceDefault?: boolean | undefined;
  preferredContentTypes?: string[] | null | undefined;
  platformDeclaredContentTypes?: string[] | undefined;
  effectiveContentTypes?: string[] | undefined;
  lastCheckedAt?: string | null | undefined;
}

/** 与后台同源的平台目录，以及当前空间的有效账号数。 */
export interface WorkspacePlatformSummary {
  platformKey: string;
  name: string;
  /** 目录品牌图片；缺失时仅使用本地品牌资产或默认图标。 */
  logoUrl?: string | null;
  catalogAvailable: boolean;
  status: "active" | "disabled" | null;
  accountCount: number;
  allowAddAccount: boolean;
  /** 平台登记形式，不能替代账号的实际场景检查。 */
  declaredContentTypes?: string[];
  canaryCandidate?: boolean;
  /** 目录开关，不等于 canPrepare。 */
  allowPrepare: boolean;
  /** 目录开关，不等于 canSubmit。 */
  allowSubmit: boolean;
}

export interface AccountDirectoryPageQuery {
  /** 必须由调用方明确提供当前空间，不读取激活账号或默认空间兜底。 */
  workspaceId: string;
  page?: number;
  size?: number;
  query?: string;
}

export interface PlatformAccountPageQuery extends AccountDirectoryPageQuery {
  platformKey?: string;
  domain?: string;
  audience?: string;
  authStatus?: string;
}

export interface WorkspacePlatformPageQuery extends AccountDirectoryPageQuery {
  /** 精确平台键，详情上下文不使用模糊搜索结果代替。 */
  platformKey?: string;
  onlyMine?: boolean;
  status?: "active" | "disabled";
}

/**
 * 数据库分页查询一个明确空间的账号摘要。
 * @param query 空间、平台、字面关键字和分页；默认 20 条、最多 100 条。
 * @param signal 调用方取消信号，切换空间或检索条件时可取消旧请求。
 * @returns 账号摘要和总量；不切换激活账号，不触发生成或发送。
 */
export function pagePlatformAccounts(query: PlatformAccountPageQuery, signal?: AbortSignal) {
  return apiGet<AccountDirectoryPage<PlatformAccountSummary>>("/account/page", { query, signal });
}

/**
 * 分页读取统一社交媒体目录及当前空间账号数。
 * @param query 空间及筛选，onlyMine 默认 true；false 也返回尚未记录账号的目录。
 * @param signal 调用方取消信号。
 * @returns 平台摘要，不加载完整规则，不把目录开关转换为有效能力。
 */
export function pageWorkspacePlatforms(query: WorkspacePlatformPageQuery, signal?: AbortSignal) {
  return apiGet<AccountDirectoryPage<WorkspacePlatformSummary>>("/account/platform/page", { query, signal });
}
