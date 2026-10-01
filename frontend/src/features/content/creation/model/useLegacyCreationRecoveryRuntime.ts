import { computed, inject, onBeforeUnmount, ref, unref, watch, type MaybeRef } from "vue";
import { useRoute, useRouter } from "vue-router";
import type { UserSessionPayload } from "@/features/user";
import {
  recoverLegacyCreation, resolveLegacyArticleReview, type LegacyCreationRecovery,
} from "../api/legacy-creation-recovery.api";
import { legacyCreationReturnLocation, legacyRecoveryId } from "./legacy-creation-recovery";

/** 原 Command/Job 只读核对；切空间、切人和刷新均以服务端事实为准。 */
export function useLegacyCreationRecoveryRuntime() {
  const sessionSource = inject<MaybeRef<UserSessionPayload | null> | null>("shellSession", null);
  const session = computed(() => unref(sessionSource));
  const route = useRoute();
  const router = useRouter();
  const commandId = computed(() => legacyRecoveryId(route.query["commandId"]));
  const jobId = computed(() => legacyRecoveryId(route.query["taskId"]));
  const workspaceId = computed(() =>
    route.query["workspaceId"] === undefined
      ? legacyRecoveryId(String(session?.value?.activeWorkspaceId ?? ""))
      : legacyRecoveryId(route.query["workspaceId"])
  );
  const returnLocation = computed(() => legacyCreationReturnLocation(route.query));
  const available = computed(() => Boolean(
    session?.value?.authenticated && workspaceId.value
    && String(session.value.activeWorkspaceId ?? "") === workspaceId.value
    && session.value.permissions?.includes("content.read")
    && (commandId.value || jobId.value)
  ));
  const loading = ref(false);
  const error = ref("");
  const snapshot = ref<LegacyCreationRecovery | null>(null);
  const resolvingArticleId = ref("");
  let epoch = 0;
  let controller = new AbortController();

  async function reload() {
    const current = ++epoch;
    controller.abort();
    controller = new AbortController();
    snapshot.value = null;
    resolvingArticleId.value = "";
    error.value = "";
    if (!available.value) return;
    loading.value = true;
    try {
      const value = await recoverLegacyCreation({
        workspaceId: workspaceId.value,
        ...(commandId.value ? { commandId: commandId.value } : {}),
        ...(jobId.value ? { jobId: jobId.value } : {}),
      }, controller.signal);
      if (current === epoch && available.value) snapshot.value = value;
    } catch (cause) {
      if (current === epoch && available.value && !(cause instanceof DOMException && cause.name === "AbortError"))
        error.value = cause instanceof Error ? cause.message : "原任务读取失败，请核对工作空间和原链接";
    } finally {
      if (current === epoch) loading.value = false;
    }
  }

  async function openOriginal(jobIdToReview: string, articleId: string) {
    if (!available.value || !snapshot.value?.jobs.some((job) =>
      job.jobId === jobIdToReview && job.legacyArticleId === articleId
    ) || resolvingArticleId.value) return;
    const current = epoch;
    const operatorId = session?.value?.user?.id;
    resolvingArticleId.value = articleId;
    error.value = "";
    try {
      const result = await resolveLegacyArticleReview(workspaceId.value, articleId, controller.signal);
      if (current !== epoch || !available.value || session?.value?.user?.id !== operatorId
        || !legacyRecoveryId(result.contentItemId)) return;
      await router.replace({ path: "/creation/migrate", query: {
        workspaceId: workspaceId.value, contentItemId: result.contentItemId,
      } });
    } catch (cause) {
      if (current === epoch && available.value && !(cause instanceof DOMException && cause.name === "AbortError"))
        error.value = cause instanceof Error ? cause.message : "原作品无法定位，请返回旧页面人工核对";
    } finally {
      if (current === epoch) resolvingArticleId.value = "";
    }
  }

  async function openStickerOriginal() {
    const itemId = snapshot.value?.stickerPlan?.contentItemId;
    if (!available.value || !itemId || !legacyRecoveryId(itemId)
      || snapshot.value?.stickerPlan?.contentCandidatesAtLeast !== 1 || loading.value) return;
    await router.push({ path: "/creation/migrate", query: {
      workspaceId: workspaceId.value, contentItemId: itemId,
    } });
  }

  watch(() => [
    workspaceId.value, commandId.value, jobId.value,
    session?.value?.authenticated, session?.value?.activeWorkspaceId, session?.value?.user?.id,
    session?.value?.permissions?.includes("content.read"),
  ], reload, { immediate: true });
  onBeforeUnmount(() => { ++epoch; controller.abort(); });

  return { workspaceId, commandId, jobId, returnLocation, available, loading, error, snapshot, resolvingArticleId,
    reload, openOriginal, openStickerOriginal };
}
