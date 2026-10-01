import { apiGet, apiGetBlob, apiPostForm, apiPostJson } from "@/shared/api/request";

/** 服务端检查原文件所得证据；它不是正文版本、平台媒体 ID 或发布许可。 */
export interface ImmutableImage {
  schemaVersion: 1;
  assetId: string;
  workspaceId: string;
  fileName: string;
  contentType: "image/jpeg" | "image/png";
  sizeBytes: number;
  width: number;
  height: number;
  checksum: string;
}

export interface ImmutableImagePage {
  records: ImmutableImage[];
  totalCount: number;
}

/** 当前选择必须匹配素材 Owner 的唯一已登记原图；不返回对象地址。 */
export interface RegisteredImageSnapshot {
  assetId: string;
  workspaceId: string;
  fileName: string;
  sourceHash: string | null;
  image: ImmutableImage | null;
}

export interface RegisteredImageArchivePayload {
  workspaceId: string;
  assetId: string;
  expectedSourceHash: string;
  requestId: string;
}

/** 核对旧编辑器当前图片的已登记素材，不下载外部地址，不创建作品。 */
export function previewRegisteredImage(payload: { workspaceId: string; assetId?: string; reference: string },
  signal?: AbortSignal) {
  return apiPostJson<RegisteredImageSnapshot>("/material/image/registered/preview", payload, { signal });
}

/** 明确确认后复制已审阅原图；永久键必须先保存，未知结果只读恢复。 */
export function archiveRegisteredImage(payload: RegisteredImageArchivePayload, signal?: AbortSignal) {
  return apiPostJson<ImmutableImage>("/material/image/registered/archive", payload, { signal });
}

/** 只读恢复原登记原图归档，不能换 ID、摘要或请求键。 */
export function recoverRegisteredImage(payload: RegisteredImageArchivePayload, signal?: AbortSignal) {
  return apiGet<ImmutableImage>("/material/image/registered/recovery", { query: { ...payload }, signal });
}

/** 正文已保存的证据足以读取字节，不依赖可展示文件名或短期 URL。 */
export type ImmutableImageReference = Omit<ImmutableImage, "fileName">;

/** 与 material 图片检查上限一致，实际格式和画布仍由后端解码检查。 */
export const IMMUTABLE_IMAGE_MAX_BYTES = 10_000_000;

/**
 * 上传原样 JPEG/PNG，创建不可变素材和审计，不自动插入正文或替换封面。
 * @param workspaceId 明确工作空间，不依赖当前激活账号。
 * @param requestId 调用方生成并保留的小写 UUID；重试必须保留同一键和同一文件。
 * @param file 用户明确选择的图片；File 不应写入 Pinia 持久缓存。
 * @param signal 中止等待不能保证服务端未完成，结果未知时使用原键恢复。
 * @returns 原或新图片证据，不包含临时 URL 或对象 Key。
 */
export function uploadImmutableImage(workspaceId: string, requestId: string, file: File, signal?: AbortSignal) {
  const data = new FormData();
  data.append("workspaceId", workspaceId);
  data.append("requestId", requestId);
  data.append("file", file);
  return apiPostForm<ImmutableImage>("/material/image/upload", data, { signal });
}

/**
 * 查询原上传结果，不发起上传或隐式重试。
 * @param query 原空间和原 UUID，仅当前操作者可恢复自己的上传。
 * @param signal 可取消读取。
 * @returns 已提交图片；未找到只表示本次查询没有结果，不证明旧请求失败。
 */
export function recoverImmutableImage(query: { workspaceId: string; requestId: string }, signal?: AbortSignal) {
  return apiGet<ImmutableImage>("/material/image/recovery", { query, signal });
}

/**
 * 获取不可变图片元数据，不读取字节、不生成展示 URL。
 * @param query 明确空间与素材 ID。
 * @param signal 可取消读取，宿主须丢弃切换空间后晚到的结果。
 * @returns 原文件证据，旧可变素材不会被此接口自动转换。
 */
export function getImmutableImage(query: { workspaceId: string; assetId: string }, signal?: AbortSignal) {
  return apiGet<ImmutableImage>("/material/image/detail", { query, signal });
}

/**
 * 物理分页查询不可变图片目录，不包含旧图片库或图片字节。
 * @param query 明确空间，page 为 1 至 10000，size 为 1 至 50。
 * @param signal 可取消查询。
 * @returns 轻量图片证据列表；不在前端查询全量资产再分页。
 */
export function listImmutableImages(query: { workspaceId: string; page: number; size: number }, signal?: AbortSignal) {
  return apiGet<ImmutableImagePage>("/material/image/list", { query, signal });
}

/**
 * 通过统一鉴权请求读取已查看图片的原字节；不把 Token 或对象 URL 写入正文。
 * @param image 已查看且属于当前空间的原图片证据，后端重新检查权限和 checksum。
 * @param signal 可取消读取。
 * @returns 短期 Blob；宿主创建的 object URL 须在换图、换空间及卸载时释放，不进入 Pinia。
 */
export async function readImmutableImage(image: ImmutableImageReference, signal?: AbortSignal): Promise<Blob> {
  const blob = await apiGetBlob("/material/image/file", {
    query: { workspaceId: image.workspaceId, assetId: image.assetId, checksum: image.checksum },
    signal,
  });
  if (
    !["image/jpeg", "image/png"].includes(image.contentType) ||
    blob.type !== image.contentType ||
    blob.size !== image.sizeBytes ||
    blob.size <= 0 ||
    blob.size > IMMUTABLE_IMAGE_MAX_BYTES
  ) {
    // 统一错误可能仍用 HTTP 200；不能将 JSON 错误 Blob 当作图片成功显示。
    throw new Error("图片读取结果不完整，请重新读取原图片。");
  }
  return blob;
}
