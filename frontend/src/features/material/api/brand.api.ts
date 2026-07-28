import { apiPostJson } from "@/shared/api/request";

interface BrandApiRecord {
  [key: string]: unknown;
}

export interface BrandStyleLinkLearnPayload extends BrandApiRecord {
  name?: string | undefined;
  sourceUrl?: string | undefined;
}

export interface BrandStyleLinkLearnResult extends BrandApiRecord {
  message?: string | undefined;
  ok?: boolean | undefined;
  status?: string | undefined;
  themeKey?: string | undefined;
}

/**
 * 从外部链接学习品牌风格。
 * @param payload 风格名称和来源链接。
 * @returns 学习结果和生成的主题标识，会写入后端风格资产事实。
 */
export function learnBrandStyleLink(payload: BrandStyleLinkLearnPayload) {
  return apiPostJson<BrandStyleLinkLearnResult>("/material/style/link", payload);
}
