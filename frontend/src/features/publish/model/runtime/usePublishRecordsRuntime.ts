import { computed, onMounted } from "vue";
import { storeToRefs } from "pinia";
import { useRouter } from "vue-router";

import {
  buildCommandIdempotencyKey,
  commandJson,
  confirmCommandForExecution,
  createCommand,
  resolveCommandContext,
} from "@/features/execution/command";
import type { PlatformId } from "@/features/execution/command";
import { deletePublishRecord, deletePublishRecordsByKind, getPublishRecords } from "../../api";
import { usePublishConfirmationStore } from "../state";
import type { PublishRecordItem, PublishRecordsPayload } from "../state";
import type { PublishRecord } from "../../types";

type RecordsRuntimeRecord = PublishRecord;

interface RouterLike {
  push: (to: unknown) => unknown;
  replace: (to: unknown) => unknown;
}

interface NotifyLike {
  success?: ((message: string) => void) | undefined;
  error?: ((message: string) => void) | undefined;
  info?: ((message: string) => void) | undefined;
}

interface RecordsPageRuntimeOptions {
  router?: RouterLike | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  notify?: NotifyLike | undefined;
}

const recordKindTabs = [
  { key: "article", label: "微信公众号" },
  { key: "sticker", label: "微信贴图号" },
];

function isRecord(value: unknown): value is RecordsRuntimeRecord {
  return value !== null && typeof value === "object";
}

function asRecord(value: unknown): RecordsRuntimeRecord {
  return isRecord(value) ? value : {};
}

function asPublishRecords(value: unknown): PublishRecordItem[] {
  return Array.isArray(value) ? (value as PublishRecordItem[]) : [];
}

function getRedirectTo(error: unknown) {
  return isRecord(error) ? error["redirectTo"] : "";
}

function getErrorMessage(error: unknown, fallback: string) {
  if (!isRecord(error)) return fallback;
  return String(error["message"] || fallback);
}

function notifyMessage(value: unknown, fallback: string) {
  return String(value || fallback);
}

function isStickerRecord(item: unknown) {
  const record = asRecord(item);
  const kind = String(
    record["contentKind"] || record["recordKind"] || record["sourceType"] || record["sourceTypeLabel"] || ""
  ).toLowerCase();
  return kind.includes("sticker") || kind.includes("贴图");
}

function resolveArticleRecordId(record: unknown) {
  const item = asRecord(record);
  const rawId = item["articleId"] ?? item["id"];
  const numericId = Number(rawId);
  if (!Number.isInteger(numericId) || numericId <= 0) return "";
  return String(numericId);
}

function payloadStickerRecords(payload: unknown) {
  const record = asRecord(payload);
  return asPublishRecords(record["stickerRecords"]);
}

export function usePublishRecordsRuntime(options: RecordsPageRuntimeOptions = {}) {
  const router = options.router || useRouter();
  const refreshShellSession = options.refreshShellSession || (async () => {});
  const notify = options.notify || {};
  const publishStore = usePublishConfirmationStore();
  publishStore.resetRecordsState();
  const { recordsActiveRecordKind, recordsState } = storeToRefs(publishStore);
  const activeRecordKind = recordsActiveRecordKind;
  const state = recordsState.value;

  const articleRecords = computed(() =>
    asPublishRecords(state.payload?.records).filter((item) => !isStickerRecord(item))
  );

  const stickerRecords = computed(() => {
    const explicitStickerRecords = payloadStickerRecords(state.payload);
    const mixedStickerRecords = asPublishRecords(state.payload?.records).filter((item) => isStickerRecord(item));
    return [...explicitStickerRecords, ...mixedStickerRecords];
  });

  const currentRecords = computed(() =>
    activeRecordKind.value === "sticker" ? stickerRecords.value : articleRecords.value
  );
  const currentRecordsCount = computed(() => currentRecords.value.length);
  const activeRecordKindLabel = computed(
    () => recordKindTabs.find((item) => item.key === activeRecordKind.value)?.label || "发布记录"
  );

  const currentEmptyDescription = computed(() =>
    activeRecordKind.value === "sticker" ? "暂无微信贴图号发布记录" : "暂无微信公众号发布记录"
  );

  const deleteBusy = computed(() => state.deletingAll || Boolean(state.deletingId));
  const deleteConfirmTitle = computed(() => {
    if (state.deleteConfirm.mode === "single") return "删除这条发布记录？";
    return `删除全部${activeRecordKindLabel.value}发布记录？`;
  });
  const deleteConfirmDescription = computed(() => {
    if (state.deleteConfirm.mode === "single") {
      return "只会删除本地发布记录，不会撤回已经发送到微信草稿箱的内容。";
    }
    return activeRecordKind.value === "sticker"
      ? "只会删除当前“微信贴图号”胶囊里的发布记录，不会影响微信公众号记录。"
      : "只会删除当前“微信公众号”胶囊里的发布记录，不会影响微信贴图号记录，也不会撤回已发送到微信草稿箱的内容。";
  });
  const deleteConfirmMeta = computed(() => {
    if (state.deleteConfirm.mode === "single") {
      return String(state.deleteConfirm.item?.["title"] || "未命名发布记录");
    }
    return `${currentRecordsCount.value} 条${activeRecordKindLabel.value}发布记录`;
  });

  function recordStatusColor(status: unknown) {
    if (status === "published") return "green";
    if (status === "ready_to_publish") return "gold";
    return "default";
  }

  async function load() {
    state.loading = true;
    state.error = "";
    try {
      state.payload = await getPublishRecords();
      await refreshShellSession();
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router.replace(redirect);
        return;
      }
      state.error = getErrorMessage(error, "发布记录加载失败");
    } finally {
      state.loading = false;
    }
  }

  function openRecord(record: PublishRecordItem) {
    const item = record;
    if (isStickerRecord(item)) {
      const target = item.detailUrl || item.publishUrl || item.recordUrl || "";
      if (target) {
        router.push(target);
        return;
      }
    }
    router.push({
      path: "/publish",
      query: { contentItemId: String(item["contentItemId"] || item.articleId || item.id || ""), mode: "view" },
    });
  }

  function closeDeleteConfirm() {
    if (deleteBusy.value) return;
    state.deleteConfirm.open = false;
    state.deleteConfirm.mode = "";
    state.deleteConfirm.item = null;
  }

  function removeCurrentRecords() {
    if (!currentRecordsCount.value) return;
    state.deleteConfirm.mode = "all";
    state.deleteConfirm.item = null;
    state.deleteConfirm.open = true;
  }

  function removeRecord(record: PublishRecordItem | null | undefined) {
    if (!record) return;
    state.deleteConfirm.mode = "single";
    state.deleteConfirm.item = record;
    state.deleteConfirm.open = true;
  }

  async function createConfirmedDeleteCommand(
    commandType: string,
    idempotencyPrefix: string,
    requestPayload: Record<string, unknown>,
    metaPayload: Record<string, unknown> = {}
  ): Promise<PlatformId> {
    const commandContext = resolveCommandContext(state.payload?.session);
    if (!commandContext) {
      throw new Error("缺少工作空间上下文，无法确认删除操作");
    }
    const command = await createCommand({
      ...commandContext,
      commandType,
      commandSource: "web",
      idempotencyKey: buildCommandIdempotencyKey(idempotencyPrefix),
      riskLevel: "high",
      requiresConfirmation: true,
      requestJson: commandJson(requestPayload),
      policySnapshotJson: commandJson({ confirmation: "dashboardDeleteModal" }),
      metaJson: commandJson({
        commandEntry: "publish.records",
        ...metaPayload,
      }),
    });
    const executableCommand = await confirmCommandForExecution(commandContext, command, {
      decisionSource: "dashboardDeleteModal",
      ...requestPayload,
    });
    return executableCommand.commandId;
  }

  async function executeDeleteCurrentRecords() {
    if (!currentRecordsCount.value) {
      state.deleteConfirm.open = false;
      return;
    }
    state.deletingAll = true;
    try {
      const kind = String(activeRecordKind.value);
      const commandId = await createConfirmedDeleteCommand(
        "publish.delete_records_by_kind",
        "publish-records-delete-by-kind",
        {
          kind,
          count: currentRecordsCount.value,
        },
        {
          recordKind: kind,
          batch: true,
        }
      );
      const result = await deletePublishRecordsByKind(kind, { commandId });
      state.payload = result;
      notify.success?.(notifyMessage(result.message, "发布记录已删除"));
      await refreshShellSession();
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router.replace(redirect);
        return;
      }
      notify.error?.(getErrorMessage(error, "一键删除发布记录失败"));
    } finally {
      state.deletingAll = false;
    }
  }

  async function executeDeleteRecord(record: PublishRecordItem) {
    if (activeRecordKind.value === "sticker" || isStickerRecord(record)) {
      notify.info?.("当前微信贴图号发布记录暂无本地记录可删除");
      return;
    }
    const recordId = resolveArticleRecordId(record);
    if (!recordId) {
      notify.error?.("这条发布记录缺少文章 ID，无法删除");
      return;
    }
    state.deletingId = notifyMessage(record.id, "");
    try {
      const commandId = await createConfirmedDeleteCommand(
        "publish.delete_record",
        "publish-record-delete",
        {
          articleId: recordId,
          recordId: record.id,
        },
        {
          recordKind: "article",
        }
      );
      const result = await deletePublishRecord(recordId, { commandId });
      state.payload = result;
      notify.success?.(notifyMessage(result.message, "发布记录已删除"));
      await refreshShellSession();
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router.replace(redirect);
        return;
      }
      notify.error?.(getErrorMessage(error, "删除发布记录失败"));
    } finally {
      state.deletingId = null;
    }
  }

  async function confirmDeleteRecords() {
    const mode = state.deleteConfirm.mode;
    const item = state.deleteConfirm.item;
    if (mode === "single" && item) {
      await executeDeleteRecord(item);
    } else {
      await executeDeleteCurrentRecords();
    }
    state.deleteConfirm.open = false;
    state.deleteConfirm.mode = "";
    state.deleteConfirm.item = null;
  }

  onMounted(load);

  return {
    activeRecordKind,
    activeRecordKindLabel,
    closeDeleteConfirm,
    confirmDeleteRecords,
    currentEmptyDescription,
    currentRecords,
    currentRecordsCount,
    deleteBusy,
    deleteConfirmDescription,
    deleteConfirmMeta,
    deleteConfirmTitle,
    openRecord,
    recordKindTabs,
    recordStatusColor,
    removeCurrentRecords,
    removeRecord,
    state,
  };
}
