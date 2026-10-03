import type {
  PlatformEvidenceType,
  SocialPlatform,
  SocialPlatformScene,
} from './social-platform.api';

import { requestClient } from '#/api/request';

/** 专用错误码仅用于此配置包协议；网络错误不表示导入失败。 */
export const PLATFORM_CONFIG_ERROR = {
  dependencyAcceptanceRequired: 13_031,
  identityUnsupported: 13_030,
  invalidPackage: 13_028,
  invalidReceipt: 13_033,
  invalidRule: 13_006,
  previewChanged: 13_029,
  requestConflict: 13_032,
  versionConflict: 13_008,
} as const;

/** 原始 JSON 文本进入专用严格解析器；禁止 JSON.parse 后丢弃未知字段再提交。 */
export interface PlatformConfigPackage {
  formatVersion: 1 | 2;
  platformKey: string;
  packageHash: string;
  packageJson: string;
}

export interface PlatformConfigPreview {
  packageJson: string;
  packageHash: string;
  previewHash: string;
  existingPlatform: null | SocialPlatform;
  scenes: {
    sceneKey: string;
    existingScene: null | SocialPlatformScene;
    identityMatches: boolean;
    importedRuleHash: string;
    platformIdentitySupported: boolean;
    adapterVersion: null | number;
    missingCapabilities: { code: string; message: string }[];
  }[];
  importAllowed: boolean;
  requiresDependencyAcceptance: boolean;
}

/** 原提交回执；原草稿的最新状态需通过规则接口重新读取。 */
export interface PlatformConfigImportResult {
  importId: string;
  requestId: string;
  packageHash: string;
  platformKey: string;
  createdPlatform: boolean;
  rules: {
    sceneKey: string;
    createdScene: boolean;
    ruleBundleId: string;
    versionNo: number;
    ruleHash: string;
    /** 未核实公开引用，不能冒用为本环境已查阅或真实联调证据。 */
    references: {
      sourceType: PlatformEvidenceType;
      sourceReference: string;
    }[];
  }[];
}

/** committed=false 仅表示本次查询没看到已提交回执。 */
export type PlatformConfigImportLookup = { requestId: string } & (
  | { committed: false; result: null }
  | { committed: true; result: PlatformConfigImportResult }
);

export interface PlatformConfigImportPayload {
  packageJson: string;
  /** 小写 UUID；超时后只能按完全相同的条件重试或回查，不能自行换键。 */
  requestId: string;
  previewHash: string;
  acceptMissingDependencies: boolean;
  /** 最多 500 字符，不得输入凭据或私人原文。 */
  reason: string;
}

/** 所有 ID 和 CAS 都保留 Long 字符串，不能转为 JS number。 */
export interface PlatformConfigExportPayload {
  platformKey: string;
  expectedPlatformVersion: string;
  /** 一包最多 16 个场景，每个场景一份已查看规则。 */
  rules: {
    ruleBundleId: string;
    expectedSceneVersion: string;
    expectedRuleVersion: string;
    ruleHash: string;
    /** 每场景最多 16 条，空数组表示不导出证据引用。 */
    evidenceIds: string[];
  }[];
}

/**
 * 预览有限配置包、当前目录 CAS 与代码依赖，不写库、不联网。
 * @param packageJson 原始封套 JSON，UTF-8 不超过 1 MiB。
 * @param signal 只读取消信号，调用方处理晚到响应。
 * @returns 明确身份冲突及能力缺口；不是上线或投递许可。
 */
export function previewPlatformConfigPackage(
  packageJson: string,
  signal?: AbortSignal,
) {
  return requestClient.post<PlatformConfigPreview>(
    '/account/admin/socialPlatform/configPackage/preview',
    { packageJson },
    { signal },
  );
}

/**
 * 按已查看预览原子创建草稿并审计，不改现有平台开关或生效指针。
 * @param payload 固定原包、预览、原因、缺口接受值和永久请求键。
 * @returns 原始导入回执；同键同条件重放不重复创建版本。
 */
export function importPlatformConfigPackage(
  payload: PlatformConfigImportPayload,
) {
  return requestClient.post<PlatformConfigImportResult>(
    '/account/admin/socialPlatform/configPackage/import',
    payload,
  );
}

/**
 * 原管理员按原请求键只读恢复导入回执，不能查询他人的请求。
 * @param requestId 原小写 UUID，不能因查无记录更换。
 * @param signal 只读取消信号。
 * @returns 已提交回执或尚未观察到提交；不会自行重新导入。
 */
export function getPlatformConfigImportResult(
  requestId: string,
  signal?: AbortSignal,
) {
  return requestClient.get<PlatformConfigImportLookup>(
    '/account/admin/socialPlatform/configPackage/importResult',
    { params: { requestId }, signal },
  );
}

/**
 * 导出明确版本与选中的公开引用，写脱敏导出审计，不调用外部平台。
 * @param payload 选中规则的 CAS/hash 与证据 ID，禁止依赖列表顺序猜测最新版本。
 * @returns 可下载 JSON 封套，不含账号、凭据、激活标记或私人资料说明。
 */
export function exportPlatformConfigPackage(
  payload: PlatformConfigExportPayload,
) {
  return requestClient.post<PlatformConfigPackage>(
    '/account/admin/socialPlatform/configPackage/export',
    payload,
  );
}
