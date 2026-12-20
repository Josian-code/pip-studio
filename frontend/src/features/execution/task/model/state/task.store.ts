import { reactive } from "vue";
import { defineStore } from "pinia";

import { cancelTask as cancelTaskApi, getTask, retryTask as retryTaskApi } from "../../api";
import { createSseConnection, type SseConnection } from "@/shared/api/stream";
import type {
  TaskArticle,
  TaskDetail,
  TaskDetailPayload,
  TaskId,
  TaskJobArtifact,
  TaskJobEvent,
  TaskJobFacts,
} from "../../api";

export interface TaskRecord {
  [key: string]: unknown;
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
  const detailState = reactive<TaskDetailState>({
    loading: true,
    error: "",
    payload: null,
    pendingAction: "",
  });

  let detailEventSource: SseConnection | null = null;

  function resetDetailState() {
    detailState.loading = true;
    detailState.error = "";
    detailState.payload = null;
    detailState.pendingAction = "";
  }

  function setDetailError(message: string) {
    detailState.error = message;
  }

  function setDetailLoading(value: boolean) {
    detailState.loading = value;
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

  function closeDetailStream() {
    if (detailEventSource) {
      detailEventSource.close();
      detailEventSource = null;
    }
  }

  function connectDetailStream(taskId: TaskId | undefined, workspaceId: string) {
    closeDetailStream();
    if (!taskId) return;

    const lastEventSeq = jobEventSeq(detailState.payload?.job || null);
    detailEventSource = createSseConnection("/execution/job/events", {
      lastEventSeq,
      getLastEventSeq: () => jobEventSeq(detailState.payload?.job),
      query: { jobId: String(taskId), workspaceId },
      handlers: [
        {
          event: "task",
          onMessage: (payload) => {
            if (!isRecord(payload) || !isRecord(payload["task"])) return;
            const task = payload["task"];
            if (
              String(task["id"]) !== String(taskId) ||
              String(task["workspaceId"]) !== workspaceId ||
              String(detailState.payload?.task?.id) !== String(taskId) ||
              String(detailState.payload?.task?.workspaceId) !== workspaceId
            )
              return;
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

  async function loadTaskDetail(taskId: TaskId, workspaceId: string, signal: AbortSignal) {
    detailState.loading = true;
    detailState.error = "";
    const data = await getTask(taskId, workspaceId, signal);
    if (signal.aborted) return;
    if (String(data.task?.workspaceId) !== workspaceId || String(data.task?.id) !== String(taskId))
      throw new Error("任务不存在或已无权查看");
    detailState.payload = data;
  }

  async function cancelTask(taskId: TaskId, workspaceId: string) {
    const result = await cancelTaskApi(taskId, workspaceId);
    if (isRecord(result) && result.task && String(detailState.payload?.task?.id) === String(taskId)) {
      syncTask(result.task);
    }
    return result;
  }

  function retryTask(taskId: TaskId, workspaceId: string) {
    return retryTaskApi(taskId, workspaceId);
  }

  return {
    cancelTask,
    closeDetailStream,
    connectDetailStream,
    detailState,
    loadTaskDetail,
    resetDetailState,
    retryTask,
    setDetailError,
    setDetailLoading,
    setDetailPendingAction,
    syncArticle,
    syncJob,
    syncTask,
  };
});
