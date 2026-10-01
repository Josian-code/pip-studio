import { apiGet, apiPostJson } from "@/shared/api/request";

/** 旧贴图编辑器当前完成稿；原素材身份由服务端重新核对。 */
export interface LegacyGalleryHandoff {
  id: string;
  workspaceId: string;
  contentItemId: string | null;
  sourceBodyId: string | null;
  sourceHash: string | null;
  title: string;
  caption: string;
  images: { assetId: string; reference: string; name: string }[];
}

/** 短期保存原完成稿以便刷新/跨实例恢复，不归档素材或创建作品。 */
export function stageLegacyGalleryHandoff(payload: {
  workspaceId: string;
  contentItemId: string | null;
  title: string;
  caption: string;
  images: { assetId?: string; reference: string; name: string }[];
}) {
  return apiPostJson<LegacyGalleryHandoff>("/content/legacy/gallery-handoff/stage", payload);
}

/** 只读恢复原交接 ID；过期后必须返回编辑器重新交接。 */
export function getLegacyGalleryHandoff(workspaceId: string, id: string, signal?: AbortSignal) {
  return apiGet<LegacyGalleryHandoff>("/content/legacy/gallery-handoff/detail",
    { query: { workspaceId, id }, signal });
}
