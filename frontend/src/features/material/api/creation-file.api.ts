import { apiPostForm } from "@/shared/api/request";

/** 现有直接上传返回的稳定引用，不把公开 URL 当成创作证据。 */
export interface CreationFile {
  fileName: string;
  storageKey: string;
  fileUrl: string;
}

/**
 * 使用现有文件链路上传创作资料，不解析、不调用模型；文字、文档和音视频的可读性由来源读取任务复查。
 * @param workspaceId 明确空间，不依赖全局激活账号或会话默认空间。
 * @param file 用户选择的资料，实际可读性仍由来源读取任务检查。
 * @returns 稳定对象 Key；移除 Brief 引用不会删除该对象。
 */
export function uploadCreationFile(workspaceId: string, file: File) {
  const data = new FormData();
  data.append("workspaceId", workspaceId);
  data.append("file", file);
  return apiPostForm<CreationFile>("/file/creationUpload", data);
}
