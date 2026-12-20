import { ref, shallowRef, watch, type Ref } from "vue";
import { getTaskGroup, type WorkspaceTask } from "../../api/task-feed.api";
import { isTaskAccessError, useTaskFeedStore } from "../state/taskFeed.store";

/** 速览与详情按需读取一个组，原回执变化或显式刷新时重新校验归属。 */
export function useTaskGroup(jobId: Ref<string>) {
  const feed = useTaskFeedStore();
  const group = shallowRef<WorkspaceTask | null>(null);
  const loading = ref(false);
  const error = ref("");
  const requested = ref(0);
  const unavailable = ref(false);

  watch(
    [
      jobId,
      () => feed.memberKey,
      () => feed.denied,
      () => feed.visible,
      () => feed.revision,
      () => feed.refreshKey,
      requested,
    ],
    async ([id, scope, denied, visible], old, onCleanup) => {
      const workspaceId = feed.workspaceId;
      if (id !== old[0] || scope !== old[1] || denied) {
        group.value = null;
        unavailable.value = denied;
        error.value = "";
      }
      loading.value = false;
      if (!id || !scope || denied || !visible) return;
      const controller = new AbortController();
      onCleanup(() => controller.abort());
      loading.value = true;
      try {
        const data = await getTaskGroup(workspaceId, id, controller.signal);
        if (controller.signal.aborted) return;
        if (data.workspaceId !== workspaceId || (data.jobId !== id && !data.targets.some((row) => row.jobId === id))) {
          group.value = null;
          unavailable.value = true;
          throw new Error("任务已变化");
        }
        group.value = data;
        unavailable.value = false;
        error.value = "";
      } catch (reason) {
        if (controller.signal.aborted) return;
        if (isTaskAccessError(reason)) {
          group.value = null;
          unavailable.value = true;
          error.value = "任务不存在或已无权查看";
        } else error.value = "暂时无法读取任务进度";
      } finally {
        if (!controller.signal.aborted) loading.value = false;
      }
    },
    { immediate: true }
  );
  return {
    group,
    loading,
    error,
    unavailable,
    reload: () => {
      requested.value++;
    },
  };
}
