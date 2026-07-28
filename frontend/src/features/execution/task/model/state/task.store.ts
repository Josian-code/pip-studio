import { reactive } from "vue";
import { defineStore } from "pinia";

import { cancelTask as cancelTaskApi, getTask, getTasks, retryTask as retryTaskApi } from "../../api";
import { createSseConnection, type SseConnection } from "@/shared/api/stream";
import type {
  TaskArticle,
  TaskDetail,
  TaskDetailPayload,
  TaskId,
  TaskJobArtifact,
  TaskJobEvent,
  TaskJobFacts,
  TaskListPayload,
  TaskSummary,
} from "../../api";

export interface TaskRecord {
  [key: string]: unknown;
}

export interface TaskListState {
  loading: boolean;
  error: string;
  payload: TaskListPayload | null;
  cancelingId: TaskId | null;
}

export interface TaskDetailState {
  loading: boolean;
  error: string;
  payload: TaskDetailPayload | null;
  pendingAction: string;
}

function isRecord(value: unknown): value is TaskRecord {
  return Boolean(value && typeof value === "object" && !Array.isArray(value));
}

export const useTaskStore = defineStore("task", () => {
  const listState = reactive<TaskListState>({
    loading: true,
    error: "",
    payload: null,
    cancelingId: null,
  });

  const detailState = reactive<TaskDetailState>({
    loading: true,
    error: "",
    payload: null,
    pendingAction: "",
  });

  let listEventSource: SseConnection | null = null;
  let detailEventSource: SseConnection | null = null;

  function resetListState() {
    listState.loading = true;
    listState.error = "";
    listState.payload = null;
    listState.cancelingId = null;
  }

  function resetDetailState() {
    detailState.loading = true;
    detailState.error = "";
    detailState.payload = null;
    detailState.pendingAction = "";
  }

  function setListError(message: string) {
    listState.error = message;
  }

  function setDetailError(message: string) {
    detailState.error = message;
  }

  function setListLoading(value: boolean) {
    listState.loading = value;
  }

  function setDetailLoading(value: boolean) {
    detailState.loading = value;
  }

  function setListCancelingId(taskId: TaskId | null) {
    listState.cancelingId = taskId;
  }

  function setDetailPendingAction(action: string) {
    detailState.pendingAction = action;
  }

  function toNumber(value: unknown) {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : 0;
  }

  function jobEventSeq(job: TaskJobFacts | null | undefined) {
    if (!job) return 0;
    const fromSummary = toNumber(job.lastEventSeq);
    if (fromSummary > 0) return fromSummary;
    const fromLatest = toNumber(job.latestEvent?.eventSeq);
    if (fromLatest > 0) return fromLatest;
    return job.events?.reduce((max, event) => Math.max(max, toNumber(event?.eventSeq)), 0) || 0;
  }

  function jobEventKey(event: TaskJobEvent) {
    return String(event.eventId || event.eventSeq || `${event.type || "event"}:${event.createdAt || ""}`);
  }

  function jobArtifactKey(artifact: TaskJobArtifact) {
    return String(artifact.artifactId || `${artifact.artifactType || "artifact"}:${artifact.storageKey || ""}`);
  }

  function mergeJobEvents(existing: TaskJobEvent[] | undefined, incoming: TaskJobEvent[] | undefined) {
    const merged = new Map<string, TaskJobEvent>();
    for (const event of existing || []) {
      merged.set(jobEventKey(event), event);
    }
    for (const event of incoming || []) {
      merged.set(jobEventKey(event), event);
    }
    return Array.from(merged.values()).sort((left, right) => toNumber(left.eventSeq) - toNumber(right.eventSeq));
  }

  function mergeJobArtifacts(existing: TaskJobArtifact[] | undefined, incoming: TaskJobArtifact[] | undefined) {
    const merged = new Map<string, TaskJobArtifact>();
    for (const artifact of existing || []) {
      merged.set(jobArtifactKey(artifact), artifact);
    }
    for (const artifact of incoming || []) {
      merged.set(jobArtifactKey(artifact), artifact);
    }
    return Array.from(merged.values());
  }

  function mergeJobFacts(existing: TaskJobFacts | null | undefined, incoming: TaskJobFacts) {
    return {
      ...(existing || {}),
      ...incoming,
      artifacts: mergeJobArtifacts(existing?.artifacts, incoming.artifacts),
      events: mergeJobEvents(existing?.events, incoming.events),
    } as TaskJobFacts;
  }

  function syncTasks(tasks: unknown) {
    if (!listState.payload) return;
    listState.payload.tasks = (tasks || []) as TaskSummary[];
  }

  function syncTask(nextTask: unknown) {
    if (!detailState.payload || !nextTask) return;
    detailState.payload.task = nextTask as TaskDetail;
  }

  function syncJob(nextJob: unknown) {
    if (!detailState.payload || !nextJob) return;
    detailState.payload.job = mergeJobFacts(detailState.payload.job, nextJob as TaskJobFacts);
  }

  function syncArticle(nextArticle: unknown) {
    if (!detailState.payload || !nextArticle) return;
    detailState.payload.article = nextArticle as TaskArticle;
  }

  function closeListStream() {
    if (listEventSource) {
      listEventSource.close();
      listEventSource = null;
    }
  }

  function closeDetailStream() {
    if (detailEventSource) {
      detailEventSource.close();
      detailEventSource = null;
    }
  }

  function connectListStream() {
    closeListStream();
    listEventSource = createSseConnection("/execution/job/listEvents", {
      handlers: [
        {
          event: "tasks",
          onMessage: (payload) => {
            syncTasks(isRecord(payload) ? payload["tasks"] || [] : []);
          },
        },
      ],
    });
  }

  function connectDetailStream(taskId: TaskId | undefined) {
    closeDetailStream();
    if (!taskId) return;

    const lastEventSeq = jobEventSeq(detailState.payload?.job || null);
    detailEventSource = createSseConnection("/execution/job/events", {
      lastEventSeq,
      query: { jobId: String(taskId) },
      handlers: [
        {
          event: "task",
          onMessage: (payload) => {
            if (!isRecord(payload)) return;
            syncTask(payload["task"] || null);
            syncJob(payload["job"] || null);
            if (payload["article"]) {
              syncArticle(payload["article"]);
            }
          },
        },
      ],
    });
  }

  async function loadTasks() {
    listState.loading = true;
    listState.error = "";
    listState.payload = await getTasks();
  }

  async function loadTaskDetail(taskId: TaskId) {
    detailState.loading = true;
    detailState.error = "";
    detailState.payload = await getTask(taskId);
  }

  async function cancelTask(taskId: TaskId) {
    const result = await cancelTaskApi(taskId);
    if (isRecord(result) && result.task) {
      syncTask(result.task);
    }
    return result;
  }

  function retryTask(taskId: TaskId) {
    return retryTaskApi(taskId);
  }

  return {
    cancelTask,
    closeDetailStream,
    closeListStream,
    connectDetailStream,
    connectListStream,
    detailState,
    listState,
    loadTaskDetail,
    loadTasks,
    resetDetailState,
    resetListState,
    retryTask,
    setDetailError,
    setDetailLoading,
    setDetailPendingAction,
    setListCancelingId,
    setListError,
    setListLoading,
    syncArticle,
    syncJob,
    syncTask,
    syncTasks,
  };
});
