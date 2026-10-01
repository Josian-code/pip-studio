import { apiPostJson } from "@/shared/api/request";
import type { ContentRevisionWorkspace } from "./content-revision.api";
import type { ImageEditTarget } from "./content-image-edit.api";

/** 将当前工作稿中的一张图片裁切为新的不可变素材并回写工作稿。 */
export function cropContentImage(payload: {
  workspaceId: string;
  contentItemId: string;
  contentBodyId: string;
  expectedItemVersion: string;
  expectedBodyVersion: string;
  expectedBodyHash: string;
  target: ImageEditTarget & { operation: "crop" };
  x: number;
  y: number;
  width: number;
  height: number;
  requestId: string;
}) {
  return apiPostJson<ContentRevisionWorkspace>("/content/image-crop", payload);
}
