import { computed, inject, onUnmounted, ref, watch, type Ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { confirmCommand } from "@/features/execution/command";
import {
  executeLegacyPublishResolution, getLegacyPublishResolutionSource,
  prepareLegacyPublishResolution, recoverLegacyPublishResolution,
  type LegacyPublishEvidenceSource, type LegacyPublishOutcome, type LegacyPublishRecordKind,
  type LegacyPublishResolveConfirmation, type LegacyPublishSource,
} from "../../api/legacy-publish.api";

/** 原永久请求键只用于恢复，不因失败换键自动重开。 */
const UUID_PATTERN = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
/** 人工结论必须和原始状态分开表达。 */
const OUTCOME_LABELS: Record<LegacyPublishOutcome, string> = {
  unknownLegacy: "结果仍无法核实", draftSaved: "已人工核对平台草稿",
  publicationReported: "用户报告已公开", noEffectConfirmed: "已核对原包从未投递",
};
/** 原行审阅、核对准备与确认执行的局部生命周期，不缓存历史事实。 */
export function useLegacyPublishResolutionRuntime(target: Readonly<{
  recordKind: LegacyPublishRecordKind; recordId: string;
}>) {
  const route = useRoute();
  const router = useRouter();
  const session = inject<Ref<{
    activeWorkspaceId?: string | number | null; authenticated?: boolean;
    user?: { id?: string | number }; permissions?: string[];
  } | null> | null>("shellSession", null);
  const workspaceId = computed(() => String(session?.value?.activeWorkspaceId ?? ""));
  const actor = computed(() => `${workspaceId.value}:${session?.value?.user?.id ?? ""}:${
    session?.value?.authenticated}:${session?.value?.permissions?.join(",") ?? ""}:${target.recordKind}:${target.recordId}`);
  const readable = computed(() => Boolean(workspaceId.value && session?.value?.authenticated
    && session.value.permissions?.includes("publish.read")));
  const writable = computed(() => readable.value && Boolean(session?.value?.permissions?.includes("publish.write")));
  const source = ref<LegacyPublishSource | null>(null);
  const confirmation = ref<LegacyPublishResolveConfirmation | null>(null);
  const requestId = ref("");
  const recoveredMissing = ref(false);
  const loading = ref(false);
  const busy = ref(false);
  const error = ref("");
  const mutationError = ref("");
  const outcome = ref<LegacyPublishOutcome>("unknownLegacy");
  const evidenceSource = ref<LegacyPublishEvidenceSource>("platformConsole");
  const evidenceReference = ref("");
  const note = ref("");
  const outcomeOptions = computed(() => Object.entries(OUTCOME_LABELS)
    .filter(([key]) => key !== "noEffectConfirmed" || source.value?.noEffectAvailable)
    .map(([value, label]) => ({ value, label })));
  let epoch = 0;
  let readSequence = 0;
  let readController: AbortController | null = null;
  let mutationController: AbortController | null = null;

  function valid(original: number, identity: string) {
    return original === epoch && identity === actor.value && readable.value;
  }

  async function load() {
    if (!readable.value || busy.value) return;
    readController?.abort();
    readController = new AbortController();
    const sequence = ++readSequence;
    const original = epoch;
    const identity = actor.value;
    loading.value = true;
    error.value = "";
    try {
      const value = await getLegacyPublishResolutionSource({
        workspaceId: workspaceId.value, recordKind: target.recordKind, recordId: target.recordId,
      }, readController.signal);
      if (!valid(original, identity) || sequence !== readSequence) return;
      source.value = value;
      if (outcome.value === "noEffectConfirmed" && !value.noEffectAvailable) outcome.value = "unknownLegacy";
    } catch (failure) {
      if (valid(original, identity) && sequence === readSequence) {
        source.value = null;
        error.value = failure instanceof Error ? failure.message : "原记录暂不可读取";
      }
    } finally {
      if (valid(original, identity) && sequence === readSequence) loading.value = false;
    }
  }

  async function recover() {
    if (!writable.value || busy.value || !UUID_PATTERN.test(requestId.value)) return;
    const original = epoch;
    const identity = actor.value;
    busy.value = true;
    mutationError.value = "";
    recoveredMissing.value = false;
    mutationController = new AbortController();
    try {
      const value = await recoverLegacyPublishResolution({
        workspaceId: workspaceId.value, requestId: requestId.value,
      }, mutationController.signal);
      if (!valid(original, identity)) return;
      confirmation.value = value;
      recoveredMissing.value = !value;
      if (!value) mutationError.value = "未观察到原准备结果，可继续回查或用原请求键明确重新准备";
    } catch (failure) {
      if (valid(original, identity)) mutationError.value = failure instanceof Error ? failure.message : "原核对意图暂不可读取";
    } finally {
      if (valid(original, identity)) busy.value = false;
    }
  }

  async function prepare() {
    const reviewed = source.value;
    if (!writable.value || busy.value || loading.value || !reviewed?.accountId || !reviewed.contentItemId) return;
    const observed = confirmation.value;
    const terminal = observed && ["succeeded", "rejected", "canceled", "failed"].includes(observed.status);
    const expiresAt = observed ? Date.parse(observed.expiresAt) : Number.NaN;
    const expired = observed && Number.isFinite(expiresAt) && expiresAt <= Date.now();
    if (requestId.value && !terminal && !expired && !recoveredMissing.value) {
      await recover();
      return;
    }
    if (!evidenceReference.value.trim() && !note.value.trim()) {
      mutationError.value = "请填写核对证据或说明";
      return;
    }
    const original = epoch;
    const identity = actor.value;
    const workspace = workspaceId.value;
    const key = recoveredMissing.value ? requestId.value : crypto.randomUUID();
    const input = {
      workspaceId: workspace, recordKind: reviewed.recordKind, recordId: reviewed.recordId,
      expectedSourceHash: reviewed.sourceHash, expectedResolutionId: reviewed.latestResolution?.resolutionId ?? null,
      outcome: outcome.value, evidenceSource: evidenceSource.value,
      evidenceReference: evidenceReference.value.trim(), note: note.value.trim(), requestId: key,
    };
    busy.value = true;
    mutationError.value = "";
    recoveredMissing.value = false;
    mutationController = new AbortController();
    try {
      await router.replace({ query: { ...route.query, legacyResolutionRequestId: key,
        legacyResolutionWorkspaceId: workspace } });
      if (!valid(original, identity)) return;
      requestId.value = key;
      confirmation.value = null;
      const value = await prepareLegacyPublishResolution(input, mutationController?.signal);
      if (valid(original, identity)) confirmation.value = value;
    } catch (failure) {
      if (valid(original, identity)) {
        mutationError.value = failure instanceof Error ? failure.message : "核对准备结果不明，请恢复原意图";
      }
    } finally {
      if (valid(original, identity)) busy.value = false;
    }
  }

  async function execute() {
    const intended = confirmation.value;
    const positiveReplay = intended?.status === "succeeded"
      && ["draftSaved", "publicationReported"].includes(intended.outcome);
    if (!writable.value || busy.value || !intended
      || !positiveReplay && !["awaitingConfirmation", "pendingConfirmation", "approved"].includes(intended.status)) return;
    const original = epoch;
    const identity = actor.value;
    const workspace = workspaceId.value;
    busy.value = true;
    mutationError.value = "";
    mutationController = new AbortController();
    let succeeded = false;
    try {
      if (["awaitingConfirmation", "pendingConfirmation"].includes(intended.status)) {
        await confirmCommand({ workspaceId: workspace, commandId: intended.commandId, decision: "confirmed", decisionJson: "{}" });
        if (!valid(original, identity)) return;
      }
      const result = await executeLegacyPublishResolution({ workspaceId: workspace, commandId: intended.commandId },
        mutationController.signal);
      if (!valid(original, identity)) return;
      confirmation.value = { ...intended, status: "succeeded" };
      if (source.value?.recordKind === intended.recordKind && source.value.recordId === intended.recordId) {
        source.value = { ...source.value, latestResolution: result };
      }
      succeeded = true;
    } catch (failure) {
      if (valid(original, identity)) mutationError.value = failure instanceof Error ? failure.message : "核对结果不明，请恢复原意图";
    } finally {
      if (valid(original, identity)) {
        busy.value = false;
        if (succeeded) void load();
      }
    }
  }

  function reset() {
    epoch++;
    readSequence++;
    readController?.abort();
    mutationController?.abort();
    source.value = null;
    confirmation.value = null;
    requestId.value = "";
    recoveredMissing.value = false;
    loading.value = false;
    busy.value = false;
    error.value = "";
    mutationError.value = "";
    outcome.value = "unknownLegacy";
    evidenceSource.value = "platformConsole";
    evidenceReference.value = "";
    note.value = "";
  }

  watch(actor, () => {
    reset();
    if (readable.value) void load();
    const key = String(route.query["legacyResolutionRequestId"] ?? "");
    if (writable.value && String(route.query["legacyResolutionWorkspaceId"] ?? "") === workspaceId.value
      && UUID_PATTERN.test(key)) {
      requestId.value = key;
      void recover();
    }
  }, { immediate: true, flush: "sync" });
  onUnmounted(reset);
  return {
    readable, writable, source, confirmation, requestId, loading, busy, error, mutationError,
    outcome, evidenceSource, evidenceReference, note, outcomeOptions, load, recover, prepare, execute,
    outcomeLabel: (value: LegacyPublishOutcome) => OUTCOME_LABELS[value] ?? "待核实",
  };
}
