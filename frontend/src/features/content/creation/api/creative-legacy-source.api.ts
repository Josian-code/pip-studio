import type { CreationContentType } from "@/entities/content";
import type { CreationMode, CreativeBriefSnapshot, CreativeRequirements } from "./creative-brief.api";
import type { CreativeSourceResolution } from "./creative-source.api";
import { apiPostJson } from "@/shared/api/request";

/** 原稿只作资料来源，不把原作品迁移成新目标作品。 */
export interface CreativeLegacySourceAdoptPayload {
  workspaceId: string;
  sourceContentItemId: string;
  sourceBodyId: string;
  expectedSourceHash: string;
  creationMode: CreationMode;
  accountId: string | null;
  sceneKey: string | null;
  expectedIdentityVersion: number | null;
  expectedProfileVersion: number | null;
  contentType: CreationContentType;
  presentationSubtype: string | null;
  requirements: CreativeRequirements | null;
  requestId: string;
}

export interface CreativeLegacySourceAdoption {
  brief: CreativeBriefSnapshot;
  sourceResolution: CreativeSourceResolution;
}

/**
 * 核验精确旧正文并原子创建 Brief 与来源 Job；不读取付费模型或发稿。
 * @param payload 用户审阅的来源 ID/Hash、本次条件及写前保留的永久 UUID。
 * @returns 原事务的 Brief/Job 定位，仍需在创作页审阅并采用读取证据。
 */
export function adoptCreativeLegacySource(payload: CreativeLegacySourceAdoptPayload) {
  return apiPostJson<CreativeLegacySourceAdoption>("/content/brief/adoptLegacySource", payload);
}
