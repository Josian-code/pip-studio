import { apiGet, apiPostJson } from "@/shared/api/request";
import type { AccountSnapshotQuery } from "./account-profile.api";

export interface AccountScenePreference {
  workspaceId: string;
  accountId: string;
  identityVersion: number;
  version: string | null;
  supported: boolean;
  defaultTheme: string;
  stickerDefaultImageCount: number;
  stickerDefaultRatio: string;
  stickerDefaultCaptionWords: number;
  stickerNotes: string;
}
export interface AccountScenePreferenceSavePayload extends AccountSnapshotQuery {
  expectedIdentityVersion: number;
  expectedVersion: string | null;
  defaultTheme: string;
  stickerDefaultImageCount: number;
  stickerDefaultRatio: string;
  stickerDefaultCaptionWords: number;
  stickerNotes: string;
}

/**
 * 读取显式账号现有消费者的场景默认值。
 * @param query 空间与账号；signal 用于取消旧请求。
 * @returns 无秘密快照，不初始化记录，不访问平台。
 */
export function getAccountScenePreference(query: AccountSnapshotQuery, signal?: AbortSignal) {
  return apiGet<AccountScenePreference>("/account/scenePreference/detail", { query, signal });
}
/**
 * 独立保存微信文章和贴图软偏好。
 * @param payload 账号、身份与偏好版本，以及完整默认值。
 * @returns 保存后的版本；不修改画像、连接，不发送内容。
 */
export function saveAccountScenePreference(payload: AccountScenePreferenceSavePayload) {
  return apiPostJson<AccountScenePreference>("/account/scenePreference/save", payload);
}
