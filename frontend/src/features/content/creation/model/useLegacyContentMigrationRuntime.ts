import { computed, inject, onBeforeUnmount, ref, shallowRef, unref, watch, type MaybeRef } from "vue";
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from "vue-router";
import { useEventListener } from "@vueuse/core";
import type { UserSessionPayload } from "@/features/user";
import type { RequestError } from "@/shared/api/request";
import { previewNeutralHtmlConversion } from "@/features/content/rich-editor";
import { uploadImmutableImage, recoverImmutableImage } from "@/features/material";
import { useLegacyArticleHandoffStore } from "./legacy-article-handoff.store";
import {
  adoptLegacyContent,
  archiveLegacyContentImage,
  getLegacyContentSnapshot,
  recoverLegacyContentImage,
} from "../api/content-revision.api";
import type {
  ContentDocument,
  ContentRevisionWorkspace,
  LegacyContentAdoptPayload,
  LegacyContentSnapshot,
  ContentMediaRef,
  LegacyContentImageArchivePayload,
} from "../api/content-revision.api";
import { recoverCreativeRequests } from "../api/creative-recovery.api";
import { creativeClone } from "./creative-workspace.store";
import { emptyCreativeGallery } from "../lib/empty-content-document";

/** 迁移要求内容写入；有图片时素材 Owner 继续独立核对权限。 */
const CONTENT_WRITE = "content.write";
/** 归档必须拥有原素材读取及新素材登记权限，实际判断仍在后端。 */
const MATERIAL_PERMISSIONS = ["material.read", "material.write"];
/** 与服务端永久图片请求键及图片组上限一致。 */
const IMAGE_REQUEST_KEY = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const MAX_IMAGES = 20;
/** 定位保持字符串，限制在后端有符号 bigint 范围内。 */
const MAX_ID = 9223372036854775807n;
/** 永久采用键与后端约定一致，不含正文或授权信息。 */
const REQUEST_KEY = /^[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}$/;
/** 明确输入拒绝与来源变化：后端事务已回滚，可重新审阅；网络/服务端错误仍按未知结果处理。 */
const REVIEW_REJECTION_CODES = new Set([15059, 15060]);
type MigrationSession = Pick<UserSessionPayload, "activeWorkspaceId" | "authenticated" | "permissions" | "user">;

/** 历史转换审阅运行时；不调用平台，不持久化正文到浏览器。 */
export function useLegacyContentMigrationRuntime() {
  const sessionSource = inject<MaybeRef<MigrationSession | null> | null>("shellSession", null);
  const session = computed(() => unref(sessionSource));
  const route = useRoute();
  const router = useRouter();
  const handoffs = useLegacyArticleHandoffStore();
  const handoffId = computed(() => typeof route.query["editorHandoffId"] === "string" ? route.query["editorHandoffId"] : "");
  const handoff = computed(() => handoffs.read(handoffId.value, workspaceId.value, String(session?.value?.user?.id ?? "")));
  const source = shallowRef<LegacyContentSnapshot | null>(null);
  const draft = ref<ContentDocument | null>(null);
  const adopted = shallowRef<ContentRevisionWorkspace | null>(null);
  const loading = ref(false);
  const busy = ref(false);
  const error = ref("");
  const imageCount = ref(0);
  const interacting = ref(false);
  const confirmation = ref<"adopt" | "archive" | "cover" | "leave" | null>(null);
  const coverComplete = ref(false);
  const coverKey = computed(() => typeof route.query["coverArchiveRequestId"] === "string"
    && IMAGE_REQUEST_KEY.test(route.query["coverArchiveRequestId"]) ? route.query["coverArchiveRequestId"] : "");
  const coverPending = computed(() => Boolean(coverKey.value && !coverComplete.value));
  const coverRequired = computed(() => Boolean(!coverComplete.value && (handoff.value?.coverFile
    || !handoff.value?.coverCleared && source.value?.cover)));
  const archiveComplete = ref(false);
  const archiveProgress = ref(0);
  const workspaceId = computed(() => route.query["workspaceId"] === undefined
    ? id(String(session?.value?.activeWorkspaceId ?? ""))
    : id(route.query["workspaceId"]));
  const sourceItemId = computed(() => id(route.query["contentItemId"]));
  const sourceBodyId = computed(() => id(route.query["contentBodyId"]));
  const requestId = computed(() => {
    const value = route.query["itemRequestId"];
    return typeof value === "string" && REQUEST_KEY.test(value) ? value : "";
  });
  const available = computed(() =>
    Boolean(
      session?.value?.authenticated &&
      workspaceId.value &&
      sourceItemId.value &&
      String(session.value.activeWorkspaceId ?? "") === workspaceId.value
    )
  );
  const canWrite = computed(() => available.value && Boolean(session?.value?.permissions?.includes(CONTENT_WRITE)));
  const pending = computed(() => Boolean(requestId.value && !adopted.value));
  const archiveKeys = computed<string[] | null>(() => {
    const raw = route.query["archiveKeys"];
    if (raw === undefined) return [];
    if (typeof raw !== "string") return null;
    try {
      const values: unknown = JSON.parse(raw);
      return Array.isArray(values) &&
        values.length > 0 &&
        values.length <= MAX_IMAGES &&
        values.every((key) => typeof key === "string" && (key === "" || IMAGE_REQUEST_KEY.test(key))) &&
        values.some((key) => key !== "")
        ? values
        : null;
    } catch {
      return null;
    }
  });
  const archivePending = computed(() => route.query["archiveKeys"] !== undefined && !archiveComplete.value);
  const locked = computed(
    () =>
      !canWrite.value || loading.value || busy.value || pending.value || archivePending.value || coverPending.value || Boolean(adopted.value)
  );
  const canArchive = computed(
    () =>
      canWrite.value &&
      !busy.value &&
      !loading.value &&
      !pending.value &&
      !adopted.value &&
      !coverPending.value &&
      !interacting.value &&
      !archiveComplete.value &&
      (source.value?.images.length ?? 0) + (draft.value?.media.length ?? 0) <= MAX_IMAGES &&
      Boolean(
        draft.value &&
        !draft.value.media.some((image) => image.role !== "cover") &&
        (draft.value.schemaVersion === 4 ||
          (draft.value.schemaVersion === 3 &&
            JSON.stringify(draft.value.richText) === articleConversionBaseline &&
            Boolean(source.value?.conversionHtml)))
      ) &&
      Boolean(source.value?.images.length) &&
      source.value!.images.every((image) => !image.issue && /^[a-f0-9]{64}$/.test(image.sourceHash)) &&
      MATERIAL_PERMISSIONS.every((permission) => session?.value?.permissions?.includes(permission))
  );
  const canArchiveCover = computed(() => canWrite.value && !loading.value && !busy.value && !pending.value
    && !adopted.value && !interacting.value && !archivePending.value && coverRequired.value
    && draft.value?.schemaVersion === 3 && draft.value.media.length < MAX_IMAGES
    && MATERIAL_PERMISSIONS.every((permission) => session?.value?.permissions?.includes(permission))
    && Boolean(handoff.value?.coverFile || source.value?.cover && !source.value.cover.issue));
  const originalText = computed(() => {
    if (!source.value) return "";
    const value = source.value;
    return value.contentType === "article"
      ? value.html || value.markdown
      : [value.caption, value.tagsJson].filter(Boolean).join("\n\n");
  });
  let baseline = "";
  let articleConversionBaseline = "";
  let epoch = 0;
  let controller = new AbortController();
  let internalNavigation = false;
  let leaveResolve: ((answer: boolean) => void) | null = null;
  const dirty = computed(() => Boolean(draft.value && JSON.stringify(draft.value) !== baseline));
  const identity = computed(() =>
    [
      workspaceId.value,
      sourceItemId.value,
      sourceBodyId.value,
      String(session?.value?.user?.id ?? ""),
      session?.value?.authenticated,
      String(session?.value?.activeWorkspaceId ?? ""),
      [...(session?.value?.permissions ?? [])].sort().join(","),
      JSON.stringify([route.query["workspaceId"], route.query["contentItemId"], route.query["contentBodyId"]]),
      handoffId.value,
    ].join(":")
  );

  function id(value: unknown): string {
    return typeof value === "string" && /^[1-9]\d{0,18}$/.test(value) && BigInt(value) <= MAX_ID ? value : "";
  }
  function message(cause: unknown): string {
    return cause instanceof Error ? cause.message : "请求失败，请重新核对状态";
  }
  function current(original: number): boolean {
    return original === epoch && available.value;
  }
  async function navigate(location: Parameters<typeof router.push>[0], replace = false) {
    internalNavigation = true;
    try {
      return await (replace ? router.replace(location) : router.push(location));
    } finally {
      internalNavigation = false;
    }
  }
  async function openAdopted() {
    const value = adopted.value;
    if (!available.value || !value) return;
    const transferId = handoffId.value;
    const failure = await navigate({
      path: "/creation",
      query: {
        workspaceId: value.workspaceId,
        briefId: value.briefId,
        itemId: value.contentItemId,
      },
    });
    if (!failure && transferId) handoffs.discard(transferId);
  }
  /** 只读定位原永久键，不因未找到就重建另一份作品。 */
  async function recover() {
    if (!available.value || busy.value || !requestId.value) return;
    const original = epoch;
    busy.value = true;
    error.value = "";
    try {
      const value = await recoverCreativeRequests(
        { workspaceId: workspaceId.value, itemRequestId: requestId.value },
        controller.signal
      );
      if (!current(original)) return;
      if (!value.itemId) {
        error.value = "当前尚未找到原采用结果，请稍后再次核对。不要重新采用或重复发送。";
        return;
      }
      const transferId = handoffId.value;
      const failure = await navigate({ path: "/creation", query: { workspaceId: workspaceId.value, itemId: value.itemId } });
      if (!failure && transferId) handoffs.discard(transferId);
    } catch (cause) {
      if (current(original)) error.value = message(cause);
    } finally {
      if (current(original)) busy.value = false;
    }
  }
  /** 读取旧正文；转换仅作为本地审阅稿，不自动保存或冻结。 */
  async function restore() {
    const original = ++epoch;
    controller.abort();
    controller = new AbortController();
    source.value = null;
    draft.value = null;
    adopted.value = null;
    imageCount.value = 0;
    archiveComplete.value = false;
    archiveProgress.value = 0;
    coverComplete.value = false;
    error.value = "";
    busy.value = false;
    loading.value = false;
    baseline = "";
    articleConversionBaseline = "";
    answerLeave(false);
    confirmation.value = null;
    handoffs.discardForeign(session?.value?.authenticated ? String(session.value.activeWorkspaceId ?? "") : "",
      session?.value?.authenticated ? String(session.value.user?.id ?? "") : "");
    if (!available.value) return;
    if (route.query["coverArchiveRequestId"] !== undefined && !coverKey.value) {
      error.value = "原封面请求定位无效，请返回原作品核对";
      return;
    }
    if (
      archiveKeys.value === null ||
      (route.query["archiveKeys"] !== undefined &&
        (!id(route.query["archiveBodyId"]) ||
          typeof route.query["archiveSourceHash"] !== "string" ||
          !/^[a-f0-9]{64}$/.test(route.query["archiveSourceHash"])))
    ) {
      error.value = "原图归档定位无效，请保留原页面地址并返回原作品核对。";
      return;
    }
    if (route.query["contentBodyId"] !== undefined && !sourceBodyId.value) {
      error.value = "历史正文定位无效，请返回原作品，不会替换为最新正文";
      return;
    }
    if (route.query["itemRequestId"] !== undefined) {
      if (!requestId.value) {
        error.value = "原采用请求键无效，请返回原作品。";
        return;
      }
      await recover();
      return;
    }
    if (handoffId.value && !handoff.value) {
      error.value = "本次标题、摘要或封面交接已不在当前页面会话中，请返回原编辑页重新交接；不会用旧字段替代本次修改。";
      return;
    }
    loading.value = true;
    try {
      const value = await getLegacyContentSnapshot(
        {
          workspaceId: workspaceId.value,
          contentItemId: sourceItemId.value,
          ...(sourceBodyId.value || id(route.query["archiveBodyId"])
            ? { contentBodyId: sourceBodyId.value || id(route.query["archiveBodyId"]) }
            : {}),
        },
        controller.signal
      );
      if (!current(original)) return;
      if (
        value.workspaceId !== workspaceId.value ||
        value.contentItemId !== sourceItemId.value ||
        (sourceBodyId.value && value.contentBodyId !== sourceBodyId.value)
      )
        throw new Error("历史作品所属空间不一致，请返回原作品");
      if (
        route.query["archiveKeys"] !== undefined &&
        (value.sourceHash !== route.query["archiveSourceHash"] || archiveKeys.value?.length !== value.images.length)
      ) {
        throw new Error("原正文已变化，不能用新原稿恢复旧归档。已归档图片保留在素材库，请返回原作品核对。");
      }
      source.value = value;
      const transfer = handoff.value;
      if (transfer && (transfer.sourceContentItemId !== value.contentItemId || value.contentType !== "article")) {
        throw new Error("本次编辑交接与原作品不一致，请返回原编辑页");
      }
      if (value.contentType === "image") {
        draft.value = { ...emptyCreativeGallery(), title: value.title, summary: value.caption || value.summary };
      } else if (value.html || value.images.length || value.cover && !transfer?.coverCleared || transfer?.coverFile) {
        const converted = previewNeutralHtmlConversion(value.conversionHtml || value.html);
        if (converted.imageCount !== value.images.length) throw new Error("原图数量与转换预览不一致，请返回原作品核对");
        imageCount.value = converted.imageCount;
        articleConversionBaseline = JSON.stringify(converted.document);
        draft.value = {
          schemaVersion: 3,
          contentType: "article",
          presentationSubtype: null,
          title: value.title,
          summary: value.summary,
          markdown: "",
          richText: converted.document,
          media: [],
        };
      } else {
        draft.value = {
          schemaVersion: 1,
          contentType: "article",
          presentationSubtype: null,
          title: value.title,
          summary: value.summary,
          markdown: value.markdown,
          media: [],
        };
      }
      if (transfer && draft.value) {
        draft.value = { ...draft.value, title: transfer.title, summary: transfer.summary };
      }
      baseline = JSON.stringify(draft.value);
    } catch (cause) {
      if (current(original)) error.value = message(cause);
    } finally {
      if (current(original)) loading.value = false;
    }
  }
  function change(value: ContentDocument) {
    if (!locked.value && !confirmation.value) {
      draft.value = creativeClone(value);
      if (value.media.some((image) => image.role === "cover")) coverComplete.value = true;
    }
  }
  function askAdopt() {
    if (!locked.value && !coverRequired.value && !interacting.value && draft.value && source.value) confirmation.value = "adopt";
  }
  function askCover() {
    if (canArchiveCover.value && !coverPending.value) confirmation.value = "cover";
  }
  /** 选中文件和精确历史封面走不同 Owner 路径，均按原 UUID 只读恢复。 */
  async function archiveCover() {
    if (!canArchiveCover.value || !source.value || draft.value?.schemaVersion !== 3
      || (!coverPending.value && confirmation.value !== "cover")) return;
    confirmation.value = null;
    const original = epoch;
    const snapshot = source.value;
    const document = creativeClone(draft.value);
    const documentHash = JSON.stringify(document);
    const file = handoff.value?.coverFile ?? null;
    const previousKey = coverKey.value;
    const key = previousKey || crypto.randomUUID();
    busy.value = true;
    error.value = "";
    try {
      if (!previousKey) {
        const failure = await navigate({ path: route.path, query: { ...route.query,
          coverArchiveRequestId: key, coverSourceBodyId: snapshot.contentBodyId,
          coverSourceHash: snapshot.sourceHash, coverTransferKind: file ? "upload" : "legacy" } }, true);
        if (failure || !current(original) || coverKey.value !== key) throw new Error("未能保存原封面请求定位，本次未提交");
      }
      if (route.query["coverSourceBodyId"] !== snapshot.contentBodyId || route.query["coverSourceHash"] !== snapshot.sourceHash
        || route.query["coverTransferKind"] !== (file ? "upload" : "legacy")) {
        throw new Error("原封面来源已变化，不能替换原归档请求");
      }
      const cover = snapshot.cover;
      const payload: LegacyContentImageArchivePayload | null = cover ? {
        workspaceId: workspaceId.value, sourceContentItemId: snapshot.contentItemId,
        sourceBodyId: snapshot.contentBodyId, expectedSourceHash: snapshot.sourceHash,
        position: 0, expectedImageHash: cover.sourceHash, requestId: key, mediaRole: "cover",
      } : null;
      const result = file
        ? previousKey ? await recoverImmutableImage({ workspaceId: workspaceId.value, requestId: key }, controller.signal)
          : await uploadImmutableImage(workspaceId.value, key, file, controller.signal)
        : payload ? previousKey ? await recoverLegacyContentImage(payload, controller.signal)
          : await archiveLegacyContentImage(payload) : null;
      if (!current(original)) return;
      if (!result || result.workspaceId !== workspaceId.value) throw new Error("未找到原封面处理结果");
      if (JSON.stringify(draft.value) !== documentHash) throw new Error("当前正文已变化，已登记封面保留在素材库");
      const { schemaVersion, contentType, sizeBytes, width, height, checksum } = result;
      draft.value = { ...document, media: [...document.media.filter((image) => image.role !== "cover"), {
        role: "cover", assetId: result.assetId, image: { schemaVersion, contentType, sizeBytes, width, height, checksum },
      }] };
      coverComplete.value = true;
    } catch (cause) {
      if (current(original)) error.value = `${message(cause)}。请恢复原封面请求，不会换键重传。`;
    } finally {
      if (current(original)) busy.value = false;
    }
  }
  function askArchive() {
    if (canArchive.value && !archivePending.value) confirmation.value = "archive";
  }
  /** 每张原图写入永久键后才提交；已有键一律只读恢复，未提交的位置可继续归档。 */
  async function archiveImages() {
    if (
      !canArchive.value ||
      (!archivePending.value && confirmation.value !== "archive") ||
      !source.value ||
      !draft.value ||
      ![3, 4].includes(draft.value.schemaVersion)
    )
      return;
    confirmation.value = null;
    const original = epoch;
    const snapshot = source.value;
    const originalDraft = creativeClone(draft.value);
    const originalDraftHash = JSON.stringify(originalDraft);
    const keys = [...(archiveKeys.value?.length ? archiveKeys.value : snapshot.images.map(() => ""))];
    const media: ContentMediaRef[] = [];
    busy.value = true;
    error.value = "";
    archiveProgress.value = 0;
    try {
      for (const image of snapshot.images) {
        if (!current(original)) return;
        const previousKey = keys[image.position];
        if (!previousKey) {
          keys[image.position] = crypto.randomUUID();
          const failure = await navigate(
            {
              path: route.path,
              query: {
                ...route.query,
                archiveKeys: JSON.stringify(keys),
                archiveBodyId: snapshot.contentBodyId,
                archiveSourceHash: snapshot.sourceHash,
              },
            },
            true
          );
          if (failure || !current(original) || archiveKeys.value?.[image.position] !== keys[image.position]) {
            throw new Error("未能保存原图归档请求定位，本次未提交该图片");
          }
        }
        const payload: LegacyContentImageArchivePayload = {
          workspaceId: workspaceId.value,
          sourceContentItemId: snapshot.contentItemId,
          sourceBodyId: snapshot.contentBodyId,
          expectedSourceHash: snapshot.sourceHash,
          position: image.position,
          expectedImageHash: image.sourceHash,
          requestId: keys[image.position]!,
        };
        const result = previousKey
          ? await recoverLegacyContentImage(payload, controller.signal)
          : await archiveLegacyContentImage(payload);
        if (!current(original)) return;
        if (result.workspaceId !== workspaceId.value) throw new Error("归档图片所属空间不一致");
        const { schemaVersion, contentType, sizeBytes, width, height, checksum } = result;
        media.push({
          role: originalDraft.schemaVersion === 4 ? "gallery" : "inline",
          assetId: result.assetId,
          image: { schemaVersion, contentType, sizeBytes, width, height, checksum },
        });
        archiveProgress.value = media.length;
      }
      if (JSON.stringify(draft.value) !== originalDraftHash) {
        throw new Error("转换稿已变化，归档图片已保留，不能覆盖当前编辑");
      }
      if (originalDraft.schemaVersion === 3) {
        const converted = previewNeutralHtmlConversion(
          snapshot.conversionHtml,
          media.map((image) => image.assetId)
        );
        draft.value = { ...originalDraft, richText: converted.document,
          media: [...media, ...originalDraft.media.filter((image) => image.role === "cover")] };
      } else {
        draft.value = { ...originalDraft, media };
      }
      archiveComplete.value = true;
    } catch (cause) {
      if (current(original)) error.value = `${message(cause)}。请核对原归档请求；不会换键重传。`;
    } finally {
      if (current(original)) busy.value = false;
    }
  }
  /** 用户主动重新读取时先保护本地修改，不丢弃结果未知的采用定位。 */
  async function reload() {
    if (!available.value || busy.value || pending.value || archivePending.value || coverPending.value || interacting.value) return;
    if (await guard()) await restore();
  }
  /** 写入前保存永久键；失败、超时或刷新只读取原结果，不自动换键重试。 */
  async function adopt() {
    if (confirmation.value !== "adopt" || locked.value || coverRequired.value || interacting.value || !source.value || !draft.value) return;
    confirmation.value = null;
    const original = epoch;
    const payload: LegacyContentAdoptPayload = {
      workspaceId: workspaceId.value,
      sourceContentItemId: source.value.contentItemId,
      sourceBodyId: source.value.contentBodyId,
      expectedSourceHash: source.value.sourceHash,
      requestId: crypto.randomUUID(),
      document: creativeClone(draft.value),
    };
    busy.value = true;
    error.value = "";
    try {
      const failure = await navigate(
        { path: route.path, query: { ...route.query, itemRequestId: payload.requestId } },
        true
      );
      if (failure || !current(original) || requestId.value !== payload.requestId) {
        if (current(original)) error.value = "未能保存原请求定位，本次未提交采用";
        return;
      }
      const value = await adoptLegacyContent(payload);
      if (!current(original)) return;
      adopted.value = value;
      await openAdopted();
    } catch (cause) {
      if (current(original)) {
        error.value = message(cause);
        const failure = cause as RequestError;
        if (failure.status === 200 && REVIEW_REJECTION_CODES.has(Number(failure.code))) {
          const query = { ...route.query };
          delete query["itemRequestId"];
          await navigate({ path: route.path, query }, true);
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
    if (busy.value || interacting.value) return false;
    if (!dirty.value && !pending.value && !archivePending.value && !coverPending.value && !handoffId.value) return true;
    if (leaveResolve) return false;
    confirmation.value = "leave";
    return new Promise<boolean>((resolve) => {
      leaveResolve = resolve;
    });
  }
  onBeforeRouteLeave(guard);
  onBeforeRouteUpdate(guard);
  useEventListener(window, "beforeunload", (event) => {
    if (busy.value || dirty.value || pending.value || archivePending.value || coverPending.value || handoffId.value) {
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
  return {
    workspaceId,
    available,
    source,
    draft,
    originalText,
    adopted,
    loading,
    busy,
    error,
    locked,
    pending,
    imageCount,
    canArchive,
    archivePending,
    archiveComplete,
    archiveProgress,
    coverRequired,
    coverPending,
    coverComplete,
    canArchiveCover,
    handoff,
    askCover,
    archiveCover,
    askArchive,
    archiveImages,
    interacting,
    confirmation,
    restore,
    recover,
    change,
    askAdopt,
    adopt,
    openAdopted,
    answerLeave,
    cancelConfirmation,
    reload,
  };
}
