import { computed, ref, watch } from "vue";
import { getPublishCapability } from "../../api";
import type { PublishCapabilityDetail } from "../../api/publish-capability.api";

/** 账号级场景分页只读查询；没有成品时保持发送前条件，不产生确认或任务。 */
export function useAccountSceneCapabilities(target: () => {
  workspaceId: string; accountId: string; revision: number; visible: boolean;
} | null) {
  const detail = ref<PublishCapabilityDetail | null>(null);
  const page = ref(1);
  const loading = ref(false);
  const error = ref("");
  const retry = ref(0);
  /** 与服务端默认容量一致，单位：场景数。 */
  const pageSize = 20;
  const key = computed(() => JSON.stringify(target()));
  watch(key, () => { page.value = 1; detail.value = null; }, { flush: "sync" });
  watch([key, page, retry], async (_, __, onCleanup) => {
    let active = true;
    const controller = new AbortController();
    onCleanup(() => { active = false; controller.abort(); });
    detail.value = null; error.value = ""; loading.value = false;
    const current = target();
    if (!current?.visible) return;
    loading.value = true;
    try {
      const result = await getPublishCapability({ workspaceId: current.workspaceId, accountId: current.accountId,
        page: page.value, size: pageSize }, controller.signal);
      if (active) detail.value = result;
    } catch (cause) {
      if (active) error.value = cause instanceof Error ? cause.message : "场景能力读取失败";
    } finally { if (active) loading.value = false; }
  }, { immediate: true, flush: "sync" });
  const pageCount = computed(() => Math.max(1, Math.ceil((detail.value?.totalCount || 0) / pageSize)));
  function reload() { retry.value += 1; }
  return { detail, loading, error, page, pageCount, reload };
}
