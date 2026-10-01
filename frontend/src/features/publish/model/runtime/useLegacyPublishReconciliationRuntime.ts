import { computed, inject, onUnmounted, ref, watch, type Ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { confirmCommand } from "@/features/execution/command";
import {
  executeLegacyPublishRetirement, listLegacyPublishJobs, listLegacyPublishRecords,
  prepareLegacyPublishRetirement, recoverLegacyPublishRetirement,
  type LegacyPublishJob, type LegacyPublishRecord, type LegacyPublishRecordKind,
  type LegacyRetirementConfirmation,
} from "../../api/legacy-publish.api";

/** 有界核对页大小，单位条，不加载全部历史记录。 */
const PAGE_SIZE = 25;
/** 永久停用请求键格式。 */
const UUID_PATTERN = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
/** 任务与包关联只表示本地证据质量，不代表第三方效果。 */
const LINKAGE_LABELS: Record<string, string> = {
  linked: "原包关联完整", noPackageBinding: "未找到反向绑定包", multipleBindings: "同任务绑定多个包",
  referenceMismatch: "输入引用与原包不一致", identityMismatch: "账号、命令或作品关联冲突",
  invalidReferences: "来源引用非法或冲突", deletedPackageBinding: "关联包已本地删除",
};
/** 历史核对只读分页及受控停用；恢复不自动确认或执行。 */
export function useLegacyPublishReconciliationRuntime() {
  const route = useRoute();
  const router = useRouter();
  const session = inject<Ref<{
    activeWorkspaceId?: string | number | null;
    authenticated?: boolean;
    user?: { id?: string | number };
    permissions?: string[];
  } | null> | null>("shellSession", null);
  const workspaceId = computed(() => String(session?.value?.activeWorkspaceId ?? ""));
  const identity = computed(() => `${workspaceId.value}:${session?.value?.user?.id ?? ""}:${
    session?.value?.authenticated}:${session?.value?.permissions?.join(",") ?? ""}`);
  const readable = computed(() => Boolean(session?.value?.authenticated &&
    session.value.permissions?.includes("publish.read") && workspaceId.value));
  const writable = computed(() => readable.value && Boolean(session?.value?.permissions?.includes("publish.write")));
  const tab = ref<"jobs" | LegacyPublishRecordKind>("jobs");
  const jobs = ref<LegacyPublishJob[]>([]);
  const records = ref<LegacyPublishRecord[]>([]);
  const nextCursor = ref<string | null>(null);
  const hasMore = ref(false);
  const loading = ref(false);
  const mutationBusy = ref(false);
  const error = ref("");
  const mutationError = ref("");
  const confirmation = ref<LegacyRetirementConfirmation | null>(null);
  const requestId = ref("");
  const recoveredMissing = ref(false);
  const note = ref("");
  let epoch = 0;
  let readSequence = 0;
  let readController: AbortController | null = null;
  let mutationController: AbortController | null = null;

  function valid(original: number, actor: string) {
    return original === epoch && actor === identity.value && readable.value;
  }

  async function load(next = false) {
    if (!readable.value || mutationBusy.value || next && !hasMore.value) return;
    readController?.abort();
    readController = new AbortController();
    const sequence = ++readSequence;
    const original = epoch;
    const actor = identity.value;
    const kind = tab.value;
    loading.value = true;
    error.value = "";
    try {
      const query = { workspaceId: workspaceId.value, limit: PAGE_SIZE,
        ...(next && nextCursor.value ? { afterId: nextCursor.value } : {}) };
      if (kind === "jobs") {
        const page = await listLegacyPublishJobs(query, readController.signal);
        if (!valid(original, actor) || sequence !== readSequence) return;
        jobs.value = page.items;
        hasMore.value = page.hasMore;
        nextCursor.value = page.nextCursor;
      } else {
        const page = await listLegacyPublishRecords({ ...query, recordKind: kind }, readController.signal);
        if (!valid(original, actor) || sequence !== readSequence) return;
        records.value = page.items;
        hasMore.value = page.hasMore;
        nextCursor.value = page.nextCursor;
      }
    } catch (failure) {
      if (valid(original, actor) && sequence === readSequence) {
        error.value = failure instanceof Error ? failure.message : "历史核对暂不可读取";
      }
    } finally {
      if (valid(original, actor) && sequence === readSequence) loading.value = false;
    }
  }

  async function recover() {
    if (!writable.value || mutationBusy.value || !UUID_PATTERN.test(requestId.value)) return;
    const original = epoch;
    const actor = identity.value;
    mutationBusy.value = true;
    recoveredMissing.value = false;
    mutationError.value = "";
    mutationController = new AbortController();
    try {
      const value = await recoverLegacyPublishRetirement({
        workspaceId: workspaceId.value, requestId: requestId.value,
      }, mutationController.signal);
      if (!valid(original, actor)) return;
      confirmation.value = value;
      recoveredMissing.value = !value;
      if (!value) mutationError.value = "未观察到原准备结果，可再次回查，或为选定任务用原请求键重新准备";
    } catch (failure) {
      if (valid(original, actor)) mutationError.value = failure instanceof Error ? failure.message : "原停用意图暂不可读取";
    } finally {
      if (valid(original, actor)) mutationBusy.value = false;
    }
  }

  async function prepare(job: LegacyPublishJob) {
    if (!writable.value || mutationBusy.value || !job.retirementAvailable) return;
    if (requestId.value && confirmation.value?.status !== "succeeded" && !recoveredMissing.value) {
      await recover();
      return;
    }
    const original = epoch;
    const actor = identity.value;
    const workspace = workspaceId.value;
    const key = recoveredMissing.value ? requestId.value : crypto.randomUUID();
    mutationBusy.value = true;
    recoveredMissing.value = false;
    mutationError.value = "";
    mutationController = new AbortController();
    try {
      await router.replace({ query: { ...route.query, legacyRetirementRequestId: key,
        legacyRetirementWorkspaceId: workspace } });
      if (!valid(original, actor)) return;
      requestId.value = key;
      confirmation.value = null;
      const value = await prepareLegacyPublishRetirement({
        workspaceId: workspace, jobId: job.jobId, expectedInspectionHash: job.inspectionHash,
        requestId: key, note: note.value.trim(),
      }, mutationController?.signal);
      if (valid(original, actor)) confirmation.value = value;
    } catch (failure) {
      if (valid(original, actor)) {
        mutationError.value = failure instanceof Error ? failure.message : "准备结果不明，请恢复原停用意图";
      }
    } finally {
      if (valid(original, actor)) mutationBusy.value = false;
    }
  }

  async function execute() {
    const intended = confirmation.value;
    if (!writable.value || mutationBusy.value || !intended ||
        !["awaitingConfirmation", "pendingConfirmation", "approved", "succeeded"].includes(intended.status)) return;
    const original = epoch;
    const actor = identity.value;
    const workspace = workspaceId.value;
    mutationBusy.value = true;
    mutationError.value = "";
    mutationController = new AbortController();
    try {
      if (["awaitingConfirmation", "pendingConfirmation"].includes(intended.status)) {
        await confirmCommand({ workspaceId: workspace, commandId: intended.commandId, decision: "confirmed", decisionJson: "{}" });
        if (!valid(original, actor)) return;
      }
      const result = await executeLegacyPublishRetirement({
        workspaceId: workspace, commandId: intended.commandId,
      }, mutationController.signal);
      if (!valid(original, actor)) return;
      confirmation.value = { ...intended, status: "succeeded" };
      jobs.value = jobs.value.map((job) => job.jobId === result.jobId ? result : job);
    } catch (failure) {
      if (valid(original, actor)) mutationError.value = failure instanceof Error ? failure.message : "停用结果不明，请恢复原意图";
    } finally {
      if (valid(original, actor)) mutationBusy.value = false;
    }
  }

  function reset() {
    epoch++;
    readSequence++;
    readController?.abort();
    mutationController?.abort();
    jobs.value = [];
    records.value = [];
    nextCursor.value = null;
    hasMore.value = false;
    loading.value = false;
    mutationBusy.value = false;
    confirmation.value = null;
    requestId.value = "";
    recoveredMissing.value = false;
    note.value = "";
    error.value = "";
    mutationError.value = "";
  }

  watch(identity, () => {
    reset();
    if (readable.value) void load();
    const key = String(route.query["legacyRetirementRequestId"] ?? "");
    if (writable.value && String(route.query["legacyRetirementWorkspaceId"] ?? "") === workspaceId.value
        && UUID_PATTERN.test(key)) {
      requestId.value = key;
      void recover();
    }
  }, { immediate: true, flush: "sync" });
  watch(tab, () => {
    jobs.value = [];
    records.value = [];
    nextCursor.value = null;
    hasMore.value = false;
    void load();
  });
  onUnmounted(reset);
  return {
    tab, jobs, records, readable, writable, loading, mutationBusy, error, mutationError,
    hasMore, confirmation, requestId, note, load, prepare, recover, execute,
    contextIdentity: identity,
    linkageLabel: (value: string) => LINKAGE_LABELS[value] ?? "关联待核实",
  };
}
