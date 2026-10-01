import { computed, inject, onBeforeUnmount, ref, shallowRef, unref, watch, type MaybeRef } from "vue";
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from "vue-router";
import { useEventListener } from "@vueuse/core";
import type { UserSessionPayload } from "@/features/user";
import type { RequestError } from "@/shared/api/request";
import {
  previewRegisteredImage, archiveRegisteredImage, recoverRegisteredImage,
  type RegisteredImageSnapshot,
} from "@/features/material";
import { getLegacyGalleryHandoff, type LegacyGalleryHandoff } from "../api/legacy-gallery-handoff.api";
import { creativeClone } from "./creative-workspace.store";
import {
  adoptLegacyContent, createContentRevision, getLegacyContentSnapshot,
  type ContentDocument, type ContentMediaRef, type LegacyContentSnapshot,
} from "../api/content-revision.api";
import { getCreativeBrief, saveCreativeBrief, type CreativeBriefSnapshot } from "../api/creative-brief.api";
import { recoverCreativeRequests } from "../api/creative-recovery.api";

/** 图片永久请求定位与已有素材 Owner 的 UUID 契约一致。 */
const UUID = /^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/;
/** 有界媒体数；平台能发送几张仍由平台准备阶段核对。 */
const MAX_IMAGES = 20;
/** 与历史审阅采用入口一致，明确拒绝才允许重新审阅；网络异常仍保留永久键。 */
const REVIEW_REJECTION_CODES = new Set([15059, 15060]);
type GalleryDocument = Extract<ContentDocument, { schemaVersion: 4 }>;

/** 当前完成稿迁入统一创作；不再创建旧发布命令、Job 或平台包。 */
export function useLegacyGalleryImportRuntime() {
  const sessionSource = inject<MaybeRef<UserSessionPayload | null> | null>("shellSession", null);
  const session = computed(() => unref(sessionSource));
  const route = useRoute();
  const router = useRouter();
  const workspaceId = computed(() => positiveId(route.query["workspaceId"]));
  const transferId = computed(() => typeof route.query["galleryHandoffId"] === "string" ? route.query["galleryHandoffId"] : "");
  const handoff = shallowRef<LegacyGalleryHandoff | null>(null);
  const available = computed(() => Boolean(session?.value?.authenticated && workspaceId.value
    && String(session.value.activeWorkspaceId ?? "") === workspaceId.value));
  const canWrite = computed(() => available.value && ["content.write", "material.read", "material.write"]
    .every((permission) => session?.value?.permissions?.includes(permission)));
  const snapshots = shallowRef<RegisteredImageSnapshot[]>([]);
  const source = shallowRef<LegacyContentSnapshot | null>(null);
  const document = ref<GalleryDocument | null>(null);
  const brief = shallowRef<CreativeBriefSnapshot | null>(null);
  const busy = ref(false);
  const loading = ref(false);
  const error = ref("");
  const complete = ref(false);
  const progress = ref(0);
  const confirmation = ref<"archive" | "adopt" | "leave" | null>(null);
  const itemKey = computed(() => queryKey("itemRequestId"));
  const briefKey = computed(() => queryKey("briefRequestId"));
  const archivePending = computed(() => route.query["galleryArchiveKeys"] !== undefined && !complete.value);
  const itemPending = computed(() => Boolean(itemKey.value));
  const briefPending = computed(() => Boolean(briefKey.value && !brief.value));
  const canArchive = computed(() => canWrite.value && !busy.value && !loading.value && !itemPending.value
    && !briefPending.value && !complete.value && Boolean(document.value)
    && snapshots.value.length === handoff.value?.images.length && snapshots.value.length > 0);
  const canAdopt = computed(() => canWrite.value && complete.value && !busy.value && !loading.value
    && !itemPending.value && !briefPending.value && Boolean(document.value));
  const identity = computed(() => [workspaceId.value, transferId.value, session?.value?.authenticated,
    session?.value?.activeWorkspaceId, session?.value?.user?.id,
    [...(session?.value?.permissions ?? [])].sort().join(",")].join(":"));
  let epoch = 0;
  let controller = new AbortController();
  let internalNavigation = false;
  let leaveResolve: ((answer: boolean) => void) | null = null;

  function positiveId(value: unknown) {
    return typeof value === "string" && /^[1-9]\d{0,18}$/.test(value)
      && BigInt(value) <= 9223372036854775807n ? value : "";
  }
  function queryKey(name: string) {
    const value = route.query[name];
    return typeof value === "string" && UUID.test(value) ? value : "";
  }
  function message(cause: unknown) {
    return cause instanceof Error ? cause.message : "请求失败，请核对原请求结果";
  }
  function current(original: number) {
    return epoch === original && available.value;
  }
  async function locate(query: Record<string, string | null>) {
    internalNavigation = true;
    try {
      const next = { ...route.query };
      for (const [key, value] of Object.entries(query)) {
        if (value === null) delete next[key];
        else next[key] = value;
      }
      const failure = await router.replace({ path: route.path, query: next });
      if (failure) throw new Error("未能保存永久请求定位，本次未提交");
    } finally {
      internalNavigation = false;
    }
  }
  async function open(itemId: string, original: number) {
    if (!current(original)) return;
    internalNavigation = true;
    try {
      const failure = await router.push({ path: "/creation", query: { workspaceId: workspaceId.value, itemId } });
      if (failure) throw new Error("未能打开已创建作品，请保留原请求键核对");
    } finally {
      internalNavigation = false;
    }
  }
  /** 原采用键只读恢复优先于临时会话校验，刷新也能找回已提交工作稿。 */
  async function recoverItem() {
    if (!available.value || !itemKey.value || busy.value) return;
    const original = epoch;
    busy.value = true;
    error.value = "";
    try {
      const result = await recoverCreativeRequests({ workspaceId: workspaceId.value, itemRequestId: itemKey.value },
        controller.signal);
      if (!current(original)) return;
      if (!result.itemId) throw new Error("尚未找到原采用结果，请稍后核对，不要重复采用");
      await open(result.itemId, original);
    } catch (cause) {
      if (current(original)) error.value = message(cause);
    } finally {
      if (current(original)) busy.value = false;
    }
  }
  /** 已建立条件只读恢复，不用新请求键复制条件或修改原输入。 */
  async function recoverBrief() {
    if (!available.value || !briefKey.value || busy.value) return;
    const original = epoch;
    busy.value = true;
    error.value = "";
    try {
      const result = await recoverCreativeRequests({ workspaceId: workspaceId.value, briefRequestId: briefKey.value },
        controller.signal);
      if (!current(original)) return;
      if (!result.briefId) throw new Error("尚未找到原条件保存结果，请保留原页面并稍后核对");
      const value = await getCreativeBrief({ workspaceId: workspaceId.value, briefId: result.briefId }, controller.signal);
      if (current(original)) brief.value = value;
    } catch (cause) {
      if (current(original)) error.value = message(cause);
    } finally {
      if (current(original)) busy.value = false;
    }
  }
  async function restore() {
    const original = ++epoch;
    controller.abort();
    controller = new AbortController();
    snapshots.value = [];
    handoff.value = null;
    source.value = null;
    document.value = null;
    brief.value = null;
    complete.value = false;
    progress.value = 0;
    busy.value = false;
    loading.value = false;
    error.value = "";
    answerLeave(false);
    confirmation.value = null;
    if (!available.value) return;
    for (const name of ["itemRequestId", "briefRequestId"]) {
      if (route.query[name] !== undefined && !queryKey(name)) {
        error.value = "原请求定位无效，请返回编辑器核对";
        return;
      }
    }
    if (itemKey.value) {
      await recoverItem();
      return;
    }
    if (!UUID.test(transferId.value)) {
      error.value = "图片组交接定位无效，请返回原编辑器重新交接。";
      return;
    }
    loading.value = true;
    try {
      const transfer = await getLegacyGalleryHandoff(workspaceId.value, transferId.value, controller.signal);
      if (!current(original)) return;
      if (transfer.workspaceId !== workspaceId.value || transfer.id !== transferId.value) {
        throw new Error("图片组交接身份不一致");
      }
      handoff.value = transfer;
      if (transfer.contentItemId) {
        const sourceBodyId = transfer.sourceBodyId;
        if (!sourceBodyId || !positiveId(sourceBodyId) || !transfer.sourceHash) {
          throw new Error("原历史正文定位不完整，请返回编辑器重新交接");
        }
        const value = await getLegacyContentSnapshot({ workspaceId: workspaceId.value,
          contentItemId: transfer.contentItemId, contentBodyId: sourceBodyId },
          controller.signal);
        if (!current(original)) return;
        if (value.workspaceId !== workspaceId.value || value.contentItemId !== transfer.contentItemId
          || value.contentBodyId !== sourceBodyId || value.sourceHash !== transfer.sourceHash
          || value.contentType !== "image") throw new Error("本次完成稿与原历史正文不一致");
        source.value = value;
      } else if (transfer.sourceBodyId || transfer.sourceHash) {
        throw new Error("图片组交接来源身份不一致");
      }
      const values: RegisteredImageSnapshot[] = [];
      for (const image of transfer.images) {
        const value = await previewRegisteredImage({ workspaceId: workspaceId.value,
          ...(image.assetId ? { assetId: image.assetId } : {}), reference: image.reference }, controller.signal);
        if (!current(original)) return;
        if (value.workspaceId !== workspaceId.value) throw new Error("图片所属工作空间不一致");
        values.push(value);
      }
      if (new Set(values.map((value) => value.assetId)).size !== values.length) {
        throw new Error("图片组存在重复原件，请返回编辑器核对");
      }
      snapshots.value = values;
      document.value = { schemaVersion: 4, contentType: "image", presentationSubtype: "imageGallery",
        title: transfer.title, summary: transfer.caption, markdown: "", media: [] };
      if (values.every((value) => value.image)) {
        document.value.media = values.map((value) => mediaRef(value.image!));
        complete.value = true;
      }
    } catch (cause) {
      if (current(original)) error.value = `${message(cause)}。短期交接过期后请返回原编辑器重新交接，不能用服务器的图片规划替代。`;
    } finally {
      if (current(original)) loading.value = false;
    }
    if (current(original) && briefKey.value) await recoverBrief();
  }
  function mediaRef(image: NonNullable<RegisteredImageSnapshot["image"]>): ContentMediaRef {
    const { schemaVersion, contentType, sizeBytes, width, height, checksum } = image;
    return { role: "gallery", assetId: image.assetId, image: { schemaVersion, contentType, sizeBytes, width, height, checksum } };
  }
  function fingerprint(value: RegisteredImageSnapshot) {
    return value.image ? `immutable:${value.assetId}:${value.image.checksum}` : `legacy:${value.assetId}:${value.sourceHash}`;
  }
  function askArchive() {
    if (canArchive.value && !archivePending.value) confirmation.value = "archive";
  }
  /** 逐图先保存永久键，已有键只读恢复，全部成功才填入完整有序图片组。 */
  async function archive() {
    if (!canArchive.value || !document.value || (!archivePending.value && confirmation.value !== "archive")) return;
    confirmation.value = null;
    const original = epoch;
    const values = snapshots.value;
    const doc = creativeClone(document.value);
    busy.value = true;
    error.value = "";
    progress.value = 0;
    try {
      const hashes = values.map(fingerprint);
      let keys: string[] = values.map(() => "");
      if (archivePending.value) {
        const raw = route.query["galleryArchiveKeys"];
        const rawHashes = route.query["gallerySourceHashes"];
        if (typeof raw !== "string" || typeof rawHashes !== "string") throw new Error("原归档定位无效");
        const parsed: unknown = JSON.parse(raw);
        if (!Array.isArray(parsed) || parsed.length !== values.length || parsed.length > MAX_IMAGES
          || !parsed.every((key) => typeof key === "string" && (!key || UUID.test(key)))
          || JSON.stringify(hashes) !== rawHashes) throw new Error("原图片记录已变化，不能替换原归档请求");
        keys = parsed;
      }
      const refs: ContentMediaRef[] = [];
      for (const [index, value] of values.entries()) {
        if (!current(original)) return;
        if (value.image) {
          refs.push(mediaRef(value.image));
        } else {
          const previous = keys[index];
          if (!previous) {
            keys[index] = crypto.randomUUID();
            await locate({ galleryArchiveKeys: JSON.stringify(keys), gallerySourceHashes: JSON.stringify(hashes) });
            if (!current(original)) return;
          }
          if (!value.sourceHash) throw new Error("原图片证据不完整");
          const payload = { workspaceId: workspaceId.value, assetId: value.assetId,
            expectedSourceHash: value.sourceHash, requestId: keys[index]! };
          const image = previous ? await recoverRegisteredImage(payload, controller.signal)
            : await archiveRegisteredImage(payload, controller.signal);
          if (!current(original)) return;
          if (image.workspaceId !== workspaceId.value) throw new Error("归档图片所属空间不一致");
          refs.push(mediaRef(image));
        }
        progress.value = refs.length;
      }
      document.value = { ...doc, media: refs };
      complete.value = true;
    } catch (cause) {
      if (current(original)) error.value = `${message(cause)}。请按原请求核对，不会换键重新归档。`;
    } finally {
      if (current(original)) busy.value = false;
    }
  }
  function askAdopt() {
    if (canAdopt.value) confirmation.value = "adopt";
  }
  /** 真实旧图片作品继承分发身份；纯本地完成稿通过正常条件/作品 Owner 新建。 */
  async function adopt() {
    if (!canAdopt.value || confirmation.value !== "adopt" || !document.value) return;
    confirmation.value = null;
    const original = epoch;
    const doc = creativeClone(document.value);
    const snapshot = source.value;
    busy.value = true;
    error.value = "";
    try {
      if (!snapshot && !brief.value) {
        const key = crypto.randomUUID();
        await locate({ briefRequestId: key });
        if (!current(original)) return;
        const value = await saveCreativeBrief({ workspaceId: workspaceId.value, creationRequestId: key,
          input: { entry: "creation", creationMode: "general", creationMethod: "independent",
            contentType: "image", presentationSubtype: "imageGallery", accountId: null,
            intent: "迁入用户已完成的图片组", requirements: { imageCount: doc.media.length }, sources: [] } });
        if (!current(original)) return;
        brief.value = value;
      }
      const key = crypto.randomUUID();
      await locate({ itemRequestId: key });
      if (!current(original)) return;
      const value = snapshot
        ? await adoptLegacyContent({ workspaceId: workspaceId.value, sourceContentItemId: snapshot.contentItemId,
          sourceBodyId: snapshot.contentBodyId, expectedSourceHash: snapshot.sourceHash, requestId: key, document: doc })
        : await createContentRevision({ workspaceId: workspaceId.value, briefId: brief.value!.briefId,
          expectedBriefVersion: brief.value!.version, requestId: key, document: doc });
      await open(value.contentItemId, original);
    } catch (cause) {
      if (current(original)) {
        const failure = cause as RequestError;
        if (failure.status === 200 && REVIEW_REJECTION_CODES.has(Number(failure.code))) {
          await locate({ itemRequestId: null });
          error.value = `${message(cause)}。请重新读取并审阅原稿，或返回编辑器修正完成稿。`;
        } else {
          error.value = `${message(cause)}。请核对原保存请求，不会自动重复采用。`;
        }
      }
    } finally {
      if (current(original)) busy.value = false;
    }
  }
  function answerLeave(answer: boolean) {
    const resolve = leaveResolve;
    leaveResolve = null;
    if (confirmation.value === "leave") confirmation.value = null;
    resolve?.(answer);
  }
  function cancelConfirmation() {
    answerLeave(false);
    confirmation.value = null;
  }
  function guard() {
    if (internalNavigation) return true;
    if (busy.value || loading.value || leaveResolve) return false;
    confirmation.value = "leave";
    return new Promise<boolean>((resolve) => { leaveResolve = resolve; });
  }
  function reread() {
    if (!busy.value && !loading.value && !itemPending.value && !briefPending.value && !archivePending.value) {
      void restore();
    }
  }
  function back() {
    router.back();
  }
  onBeforeRouteLeave(guard);
  onBeforeRouteUpdate(guard);
  useEventListener(window, "beforeunload", (event) => {
    if (transferId.value || itemPending.value || archivePending.value || briefPending.value) {
      event.preventDefault();
      event.returnValue = "";
    }
  });
  watch(identity, () => void restore(), { immediate: true, flush: "sync" });
  onBeforeUnmount(() => {
    ++epoch;
    controller.abort();
    answerLeave(false);
  });
  return { workspaceId, available, document, snapshots, loading, busy, error, confirmation, complete,
    progress, canArchive, canAdopt, archivePending, itemPending, briefPending, handoff,
    askArchive, archive, askAdopt, adopt, recoverItem, recoverBrief, cancelConfirmation, answerLeave, reread, back };
}
