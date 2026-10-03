import { requestClient } from '#/api/request';

/** 模型角色，不含本版未实现的视频或音频生成。 */
export type ManagedModelRole = 'executor' | 'image' | 'strategy';
/** 协议登记不表示该托管供应商已经开通、计费或验证。 */
export type ManagedModelProtocol =
  | 'image.azure_openai'
  | 'image.dashscope'
  | 'image.doubao'
  | 'image.gemini'
  | 'image.jimeng'
  | 'image.minimax'
  | 'image.openai'
  | 'image.openrouter'
  | 'image.replicate'
  | 'text.anthropic'
  | 'text.openai';

/** 内部 quotaUnit 价格，不是供应商货币报价；十进制字符串不得转为浮点数参与金额运算。 */
export interface ManagedTextPriceSpec {
  schemaVersion: 1;
  /** 每百万普通输入 token 的额度，最多八位小数。 */
  inputUnitsPerMillion: string;
  /** 空表示与普通输入同价；非空时计量必须有缓存计数。 */
  cachedInputUnitsPerMillion: null | string;
  /** 每百万输出 token 的额度，输出子项不重复收费。 */
  outputUnitsPerMillion: string;
  /** 单步骤需确认的额度上限，最多四位小数；不是供应商硬限额。 */
  maximumQuotaUnits: string;
  /** 精确响应型号，1 至 16 个，不使用前缀匹配。 */
  responseModels: string[];
}

/** 图片生成内部额度；参考图编辑须单独登记上限，不自动沿用生成价格。 */
export type ManagedImagePriceSpec = {
  schemaVersion: 1 | 2;
  quotaUnitsPerImage: string;
  referenceQuotaUnitsPerImage?: string | null;
};

/** 不可变模型条件；API 不接收密钥或任意外部地址。 */
export interface ManagedModelSpec {
  schemaVersion: 1;
  /** 受控部署引用，不能替换为 URL、API Key 或 Secret。 */
  endpointRef: string;
  model: string;
  /** 单次输入字符上限，1 至 200000；不是 token 数。 */
  maxInputCharacters: number;
  /** 文本为 1 至 131072；图片为空。 */
  maxOutputTokens: null | number;
  /** 秒，1 至 600；执行器仍需实现限时。 */
  timeoutSeconds: number;
  /** 图片显式 WxH 列表，文本为空；不是供应商已经验证支持的规格。 */
  imageSizes: string[];
  /** 必填，最长 2000 字符；未知的数据治理规则应明确标注未核实。 */
  dataHandlingNotice: string;
  /** 仅 text.openai 可登记；省略表示不能按托管价格计量，不能视为免费。 */
  textPrice?: ManagedTextPriceSpec | null;
  /** 新图片策略必填，历史无价格策略只读。 */
  imagePrice?: ManagedImagePriceSpec | null;
}

export interface ManagedModelPolicy {
  /** ID 与 CAS 为 Long 字符串，不得转换为 JS number。 */
  id: string;
  policyKey: string;
  name: string;
  role: ManagedModelRole;
  protocol: ManagedModelProtocol;
  spec: ManagedModelSpec;
  endpointIdentityHash: string;
  configurationHash: string;
  /** 控制开关，不是生产调用许可或线上能力验证。 */
  enabled: boolean;
  /** 停用仍保留当前角色默认，不选择第二个候选。 */
  selectedDefault: boolean;
  version: string;
}

export interface ManagedModelPolicyQuery {
  role?: ManagedModelRole;
  /** 从 1 开始的页码。 */
  page: number;
  /** 每页 1 至 100 条。 */
  pageSize: number;
}

export interface ManagedModelPolicyPage {
  records: ManagedModelPolicy[];
  totalCount: number;
}

export interface ManagedModelDefault {
  role: ManagedModelRole;
  /** 无默认时明确为空；存在但停用时保留策略。 */
  policy: ManagedModelPolicy | null;
}

export type ManagedModelPolicyCreatePayload = {
  name: string;
  /** 全局永久幂等键；更改条件时必须新建策略键。 */
  policyKey: string;
} & (
  | {
      role: 'executor' | 'strategy';
      spec: ManagedModelSpec & { imageSizes: []; maxOutputTokens: number; imagePrice?: null };
    }
  | {
      role: 'image';
      spec: ManagedModelSpec & { maxOutputTokens: null; textPrice?: null; imagePrice: ManagedImagePriceSpec };
    }
);

export interface ManagedModelPolicyStatePayload {
  policyId: string;
  expectedVersion: string;
  enabled: boolean;
}

/** 强制明确原默认及新目标的空值，不能省略期望值覆盖别人的更改。 */
export type ManagedModelDefaultPayload = (
  | { expectedDefaultId: null; expectedDefaultVersion: null }
  | { expectedDefaultId: string; expectedDefaultVersion: string }
) &
  (
    | { expectedVersion: null; policyId: null }
    | { expectedVersion: string; policyId: string }
  ) & { role: ManagedModelRole };

/**
 * 管理员分页读取托管模型策略。
 * @param query 角色及物理分页参数。
 * @param signal 只读取消信号，调用方需处理筛选变化后的晚到响应。
 * @returns 无秘密的策略条件与控制状态；不执行供应商请求。
 */
export function listManagedModelPolicies(
  query: ManagedModelPolicyQuery,
  signal?: AbortSignal,
) {
  return requestClient.get<ManagedModelPolicyPage>(
    '/ai/admin/managedModel/page',
    { params: query, signal },
  );
}

/**
 * 管理员读取单个策略的不可变条件和当前 CAS。
 * @param policyId 明确策略 ID。
 * @param signal 只读取消信号。
 * @returns 无秘密策略详情；不激活、不测试模型。
 */
export function getManagedModelPolicy(policyId: string, signal?: AbortSignal) {
  return requestClient.get<ManagedModelPolicy>(
    '/ai/admin/managedModel/detail',
    { params: { policyId }, signal },
  );
}

/**
 * 读取角色当前默认，不能根据某一页列表推断没有默认。
 * @param role 明确模型角色。
 * @param signal 只读取消信号。
 * @returns 当前默认或明确空值；不切换或启用其他策略。
 */
export function getManagedModelDefault(
  role: ManagedModelRole,
  signal?: AbortSignal,
) {
  return requestClient.get<ManagedModelDefault>(
    '/ai/admin/managedModel/default',
    { params: { role }, signal },
  );
}

/**
 * 登记不可变模型版本，相同永久键和条件幂等返回原版本。
 * @param payload 明确角色、永久键和无秘密条件。
 * @returns 新策略默认停用；会写库并审计，不调用模型或设置角色默认。
 */
export function createManagedModelPolicy(
  payload: ManagedModelPolicyCreatePayload,
) {
  return requestClient.post<ManagedModelPolicy>(
    '/ai/admin/managedModel/create',
    payload,
  );
}

/**
 * 按读取时的 CAS 启停指定策略。
 * @param payload 策略 ID、期望版本和新启停状态。
 * @returns 最新控制状态；会写库并审计，停用默认不会清除默认指针。
 */
export function setManagedModelPolicyState(
  payload: ManagedModelPolicyStatePayload,
) {
  return requestClient.post<ManagedModelPolicy>(
    '/ai/admin/managedModel/state',
    payload,
  );
}

/**
 * 原子切换或明确清除角色默认，不自动启用新目标。
 * @param payload 原默认和新目标的明确 ID/CAS 或空值；冲突后应重读，不能自动覆盖。
 * @returns 空成功结果；会写控制状态并审计，完成后需重读默认和受影响策略。
 */
export async function selectManagedModelDefault(
  payload: ManagedModelDefaultPayload,
): Promise<void> {
  await requestClient.post<Record<string, never>>(
    '/ai/admin/managedModel/default',
    payload,
  );
}
