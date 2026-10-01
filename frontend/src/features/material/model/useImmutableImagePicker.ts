import { onScopeDispose, ref, shallowRef, watch } from "vue";
import {
  IMMUTABLE_IMAGE_MAX_BYTES,
  listImmutableImages,
  recoverImmutableImage,
  uploadImmutableImage,
} from "../api/immutable-image.api";
import type { ImmutableImage, ImmutableImagePage } from "../api/immutable-image.api";
import type { RequestError } from "@/shared/api/request";

/** 单页只列轻量元数据，用户选择后只预览一张原图，避免并发下载整页大文件。 */
export const IMMUTABLE_IMAGE_PICKER_SIZE = 8;
/** 与后端目录页码上限一致。 */
export const IMMUTABLE_IMAGE_PICKER_MAX_PAGE = 10000;
/** 文件校验失败发生在上传和登记之前；其他错误仍按原请求结果待确认处理。 */
const INVALID_IMAGE_CODE = 16005;

/** 组件会话内的选择与上传恢复，不把 File、请求或图片字节持久化到浏览器。 */
export function useImmutableImagePicker(workspaceId: () => string, isOpen: () => boolean) {
  const page = ref(1);
  const directory = shallowRef<ImmutableImagePage>({ records: [], totalCount: 0 });
  const selected = shallowRef<ImmutableImage | null>(null);
  const listing = ref(false);
  const busy = ref(false);
  const error = ref("");
  const requestId = ref("");
  const hasUncertainAttempt = ref(false);
  const file = shallowRef<File | null>(null);
  let generation = 0;
  let disposed = false;
  let listController: AbortController | null = null;
  let writeController: AbortController | null = null;

  async function load() {
    if (disposed || !isOpen() || !workspaceId()) return;
    listController?.abort();
    const controller = new AbortController();
    listController = controller;
    const ticket = generation;
    listing.value = true;
    try {
      const result = await listImmutableImages(
        { workspaceId: workspaceId(), page: page.value, size: IMMUTABLE_IMAGE_PICKER_SIZE },
        controller.signal
      );
      if (generation === ticket && !controller.signal.aborted) directory.value = result;
    } catch (reason) {
      if (generation === ticket && !controller.signal.aborted) {
        error.value = reason instanceof Error ? reason.message : "图片目录读取失败。";
      }
    } finally {
      if (generation === ticket && listController === controller) listing.value = false;
    }
  }

  async function submit(recover: boolean) {
    if (disposed || busy.value || !requestId.value || !workspaceId() || !isOpen()) return;
    const ticket = generation;
    const scope = workspaceId();
    const id = requestId.value;
    const originalFile = file.value;
    const controller = new AbortController();
    writeController = controller;
    busy.value = true;
    error.value = "";
    try {
      const image = recover
        ? await recoverImmutableImage({ workspaceId: scope, requestId: id }, controller.signal)
        : await uploadImmutableImage(scope, id, originalFile!, controller.signal);
      if (ticket !== generation || controller.signal.aborted) return;
      selected.value = image;
      requestId.value = "";
      file.value = null;
      page.value = 1;
      await load();
    } catch (reason) {
      if (ticket === generation && !controller.signal.aborted) {
        if (!recover && !hasUncertainAttempt.value && Number((reason as RequestError)?.code) === INVALID_IMAGE_CODE) {
          requestId.value = "";
          file.value = null;
          error.value = "图片格式或尺寸不符合要求，请选择 JPEG/PNG，文件不超过 10 MB、首帧不超过 1600 万像素。";
          return;
        }
        hasUncertainAttempt.value = true;
        error.value = recover
          ? "本次未能确认原上传结果，不代表上传失败。可再次查询，或使用原文件和原请求重试。"
          : "尚未确认上传结果。请查询原上传，或使用原文件和原请求重试。";
      }
    } finally {
      if (ticket === generation && writeController === controller) busy.value = false;
    }
  }

  async function upload(value: File) {
    if (disposed || busy.value || requestId.value || !isOpen()) return;
    if (value.size <= 0 || value.size > IMMUTABLE_IMAGE_MAX_BYTES || !/\.(png|jpe?g)$/i.test(value.name)) {
      error.value = "请选择不超过 10 MB 的 JPEG 或 PNG 图片。";
      return;
    }
    if (!globalThis.crypto?.randomUUID) {
      error.value = "当前浏览器无法生成上传请求标识，请在 HTTPS 环境重试。";
      return;
    }
    requestId.value = crypto.randomUUID();
    hasUncertainAttempt.value = false;
    file.value = value;
    await submit(false);
  }

  function reset() {
    generation++;
    listController?.abort();
    writeController?.abort();
    page.value = 1;
    directory.value = { records: [], totalCount: 0 };
    selected.value = null;
    listing.value = false;
    busy.value = false;
    error.value = "";
    requestId.value = "";
    hasUncertainAttempt.value = false;
    file.value = null;
  }
  function turnPage(offset: number) {
    if (listing.value || busy.value) return;
    const next = Math.floor(offset / IMMUTABLE_IMAGE_PICKER_SIZE) + 1;
    if (next < 1 || next > IMMUTABLE_IMAGE_PICKER_MAX_PAGE) return;
    page.value = next;
    directory.value = { records: [], totalCount: directory.value.totalCount };
    void load();
  }
  watch(workspaceId, () => {
    reset();
    if (isOpen()) void load();
  });
  watch(
    isOpen,
    (open) => {
      if (open) {
        selected.value = null;
        void load();
      } else {
        listController?.abort();
        listing.value = false;
        selected.value = null;
      }
    },
    { immediate: true }
  );
  onScopeDispose(() => {
    disposed = true;
    reset();
  });
  return { page, directory, selected, listing, busy, error, requestId, load, upload, submit, turnPage };
}
