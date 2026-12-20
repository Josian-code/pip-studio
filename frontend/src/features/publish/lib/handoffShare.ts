import type { PublishHandoffArtifact } from "../api/publish-plan.api";
import { handoffContent } from "./handoffContent";

export function galleryText(title: string, content: string) {
  return content ? `${title}\n\n${content}` : title;
}

/** 系统分享只传经校验的图片及可见文案。平台和账号需要用户在接收端选择。 */
export function sharePayload(artifact: PublishHandoffArtifact, files: File[]): ShareData | null {
  if (files.length !== artifact.media.length || !navigator.canShare || !navigator.share) return null;
  const title = artifact.fields.find((item) => item.key === "title")?.value ?? "";
  const text = galleryText(title, handoffContent(artifact));
  try {
    if (!files.length) return text && navigator.canShare({ text }) ? { text } : null;
    if (navigator.canShare({ files, text })) return { files, text };
    if (navigator.canShare({ files })) return { files };
  } catch {
    return null;
  }
  return null;
}
