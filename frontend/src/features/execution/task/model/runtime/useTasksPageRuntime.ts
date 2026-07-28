import { onBeforeUnmount, onMounted } from "vue";
import { storeToRefs } from "pinia";
import { useRouter } from "vue-router";

import { useTaskStore } from "../state";
import type { TaskRecord } from "../state";

type TaskId = string | number;

interface RouterLike {
  push: (to: unknown) => unknown;
  replace: (to: unknown) => unknown;
}

interface NotifyLike {
  success?: ((message: string) => void) | undefined;
  error?: ((message: string) => void) | undefined;
}

interface TasksPageRuntimeOptions {
  router?: RouterLike | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  notify?: NotifyLike | undefined;
}

function isRecord(value: unknown): value is TaskRecord {
  return value !== null && typeof value === "object";
}

function getRedirectTo(error: unknown) {
  return isRecord(error) ? error["redirectTo"] : "";
}

function getMessage(value: unknown, fallback: string) {
  if (!isRecord(value)) return fallback;
  return String(value["message"] || fallback);
}

export function useTasksPageRuntime(options: TasksPageRuntimeOptions = {}) {
  const router = options.router || useRouter();
  const refreshShellSession = options.refreshShellSession || (async () => {});
  const notify = options.notify || {};
  const taskStore = useTaskStore();
  taskStore.resetListState();
  const { listState } = storeToRefs(taskStore);
  const state = listState.value;

  function taskStatusColor(status: unknown) {
    if (status === "completed") return "green";
    if (status === "running") return "processing";
    if (status === "queued") return "gold";
    if (status === "failed") return "red";
    if (status === "canceled") return "default";
    return "default";
  }

  function closeStream() {
    taskStore.closeListStream();
  }

  function openTask(taskId: TaskId) {
    router.push({ path: "/tasks/detail", query: { jobId: String(taskId) } });
  }

  function connectStream() {
    taskStore.connectListStream();
  }

  async function load() {
    try {
      await taskStore.loadTasks();
      await refreshShellSession();
      connectStream();
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router.replace(redirect);
        return;
      }
      taskStore.setListError(getMessage(error, "任务中心加载失败"));
    } finally {
      taskStore.setListLoading(false);
    }
  }

  async function cancelTask(taskId: TaskId) {
    taskStore.setListCancelingId(taskId);
    try {
      const result = await taskStore.cancelTask(taskId);
      notify.success?.(getMessage(result, "已请求取消任务"));
      await load();
    } catch (error) {
      notify.error?.(getMessage(error, "取消任务失败"));
    } finally {
      taskStore.setListCancelingId(null);
    }
  }

  onMounted(load);
  onBeforeUnmount(closeStream);

  return {
    cancelTask,
    openTask,
    state,
    taskStatusColor,
  };
}
