import { computed, onBeforeUnmount, ref, unref, watch } from "vue";
import { storeToRefs } from "pinia";
import type { RouteLocationRaw } from "vue-router";

import { switchAccount } from "@/features/account";
import { getCommandDetail } from "@/features/execution/command";
import { getJobDetail } from "@/features/execution";
import { appendQuery } from "@/shared/lib/query";
import { normalizeTaskOutput, parseTaskJsonRecord } from "../../lib/taskOutput";
import { useTaskStore } from "../state";
import { useTaskFeedStore } from "../state/taskFeed.store";
import { useTaskGroup } from "./useTaskGroup";
import type { TaskId, TaskJobFacts, TaskRecord } from "../state";
import type { CommandDetailResponse } from "@/features/execution/command";
import type { JobDetailResponse, JobResponse } from "@/features/execution";

interface RouteLike {
  params?: TaskRecord | undefined;
  query?: TaskRecord | undefined;
}

interface RouterLike {
  push?: ((to: RouteLocationRaw) => unknown) | undefined;
  replace?: ((to: RouteLocationRaw) => unknown) | undefined;
}

interface NotifyLike {
  error: (message: string) => void;
  success: (message: string) => void;
}

interface TaskDetailRuntimeOptions {
  route?: RouteLike | undefined;
  router?: RouterLike | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  shellSession?: unknown | undefined;
  notify?: NotifyLike | undefined;
}

const fallbackNotify = {
  error: () => {},
  success: () => {},
};

function isRecord(value: unknown): value is TaskRecord {
  return value !== null && typeof value === "object";
}

function asRecord(value: unknown): TaskRecord {
  return isRecord(value) ? value : {};
}

function getRedirectTo(error: unknown) {
  return isRecord(error) ? error["redirectTo"] : "";
}

function getMessage(value: unknown, fallback: string) {
  if (!isRecord(value)) return fallback;
  return String(value["message"] || fallback);
}

function routeTaskId(route: RouteLike | undefined): TaskId | undefined {
  const taskId = route?.query?.["jobId"] || route?.query?.["taskId"] || route?.params?.["taskId"];
  return typeof taskId === "string" || typeof taskId === "number" ? taskId : undefined;
}

function articleEditPath(contentItemId: string | number): string {
  return appendQuery("/articles/edit", { contentItemId: String(contentItemId) });
}

function hasTaskJobFacts(job: TaskJobFacts | null | undefined) {
  if (!job) return false;
  return Boolean(
    Number(job.eventCount || 0) > 0 ||
    Number(job.artifactCount || 0) > 0 ||
    job.events?.length ||
    job.artifacts?.length ||
    job.latestEvent
  );
}

function parseTaskJson(value: unknown) {
  return parseTaskJsonRecord(value);
}

function fallbackJobFromTaskFacts(currentTask: unknown, job: TaskJobFacts | null | undefined): JobResponse | null {
  const taskPayload = asRecord(currentTask);
  const jobId = job?.["jobId"] || taskPayload["jobId"] || taskPayload["id"];
  const workspaceId = job?.["workspaceId"] || taskPayload["workspaceId"];
  if (!jobId && !workspaceId) return null;
  return {
    jobId: jobId as JobResponse["jobId"],
    message: String(taskPayload["message"] || ""),
    status: String(taskPayload["status"] || ""),
    workspaceId: workspaceId as JobResponse["workspaceId"],
  };
}

export function useTaskDetailRuntime({
  route,
  router,
  refreshShellSession = async () => {},
  shellSession = null,
  notify = fallbackNotify,
}: TaskDetailRuntimeOptions = {}) {
  const taskStore = useTaskStore();
  const feed = useTaskFeedStore();
  const jobId = computed(() => String(routeTaskId(route) ?? ""));
  const { group, error: groupError, unavailable, reload } = useTaskGroup(jobId);
  taskStore.resetDetailState();
  const { detailState } = storeToRefs(taskStore);
  const state = detailState.value;
  const commandDetail = ref<CommandDetailResponse | null>(null);
  const jobDetail = ref<JobDetailResponse | null>(null);
  const jobDetailError = ref("");

  const task = computed(() => state.payload?.task || null);
  const article = computed(() => state.payload?.article || null);
  const taskJob = computed(() => state.payload?.job || null);
  const taskAccount = computed(() => state.payload?.taskAccount || null);
  const canViewTaskData = computed(() => Boolean(state.payload?.canViewTaskData));
  const taskData = computed(() => state.payload?.taskData || null);
  const taskInput = computed(() => parseTaskJson(task.value?.inputJson));
  const taskOutputRaw = computed(() => parseTaskJson(task.value?.outputJson));
  const taskOutput = computed(() => normalizeTaskOutput(taskOutputRaw.value));
  const articleHumanizer = computed(() => ({
    labels: article.value?.qualityHumanizerLabels || [],
    summary: article.value?.qualityHumanizerSummary || "",
  }));
  const agentTrace = computed(() => taskOutput.value.agentTrace || []);
  const agentRuntime = computed(() => taskOutput.value.agentRuntime || null);
  const qualityLoop = computed(() => taskOutput.value.qualityLoop || null);
  const draftReview = computed(() => taskOutput.value.draftReview || null);
  const partialContent = computed(() => String(taskOutput.value.partialContent || ""));
  const prettyInput = computed(() =>
    JSON.stringify(parseTaskJson(taskData.value?.inputJson || taskInput.value), null, 2)
  );
  const prettyOutput = computed(() =>
    JSON.stringify(parseTaskJson(taskData.value?.outputJson || taskOutputRaw.value), null, 2)
  );
  const platformCommand = computed(() => commandDetail.value?.command || null);
  const platformJob = computed(
    () => taskJob.value || jobDetail.value?.job || fallbackJobFromTaskFacts(task.value, taskJob.value)
  );
  const jobEvents = computed(() => taskJob.value?.events || jobDetail.value?.events || []);
  const jobArtifacts = computed(() => taskJob.value?.artifacts || jobDetail.value?.artifacts || []);

  function taskStatusColor(status: unknown) {
    if (status === "completed") return "green";
    if (status === "running") return "processing";
    if (status === "queued") return "gold";
    if (status === "failed") return "red";
    if (status === "canceled") return "default";
    return "default";
  }

  function agentEventColor(event: unknown) {
    const payload = asRecord(event);
    if (payload["status"] === "completed") return "green";
    if (payload["status"] === "started") return "gold";
    if (payload["status"] === "selected") return "blue";
    return "default";
  }

  function agentToolLabel(tool: unknown) {
    const labels = {
      planner: "Planner",
      collect_source: "素材工具",
      plan_outline: "结构工具",
      generate_draft: "写作工具",
      evaluate_quality: "质检工具",
      save_article: "保存工具",
      generate_title_candidates: "标题工具",
      quality_check: "质检工具",
    } as Record<string, string>;
    return labels[String(tool || "")] || String(tool || "Agent");
  }

  function agentEventLabel(event: unknown) {
    const payload = asRecord(event);
    if (!event) return "等待中";
    if (payload["tool"] === "planner") {
      return payload["nextAction"] ? `选择 ${agentToolLabel(payload["nextAction"])}` : "选择下一步";
    }
    if (payload["status"] === "started") return "开始执行";
    if (payload["status"] === "completed") return "执行完成";
    return String(payload["status"] || "处理中");
  }

  function formatTraceTime(value: unknown) {
    if (!value) return "-";
    return String(value).replace("T", " ").replace("Z", " UTC");
  }

  async function loadPlatformExecutionDetail(signal: AbortSignal) {
    commandDetail.value = null;
    jobDetail.value = null;
    jobDetailError.value = "";
    const currentTask = task.value;
    const workspaceId = currentTask?.workspaceId;
    const jobId = currentTask?.jobId || currentTask?.id;
    if (!workspaceId || !jobId) return;
    try {
      const result = await getJobDetail({ workspaceId, jobId }, signal);
      if (signal.aborted) return;
      jobDetail.value = result;
      const commandId = currentTask?.commandId || jobDetail.value?.job?.commandId;
      if (commandId) {
        const command = await getCommandDetail({ workspaceId, commandId }, signal);
        if (!signal.aborted) commandDetail.value = command;
      }
    } catch (error) {
      if (!signal.aborted && !hasTaskJobFacts(taskJob.value)) {
        jobDetailError.value = getMessage(error, "平台执行链路加载失败");
      }
    }
  }

  function closeStream() {
    taskStore.closeDetailStream();
  }

  async function load(taskId: string, workspaceId: string, signal: AbortSignal) {
    try {
      await taskStore.loadTaskDetail(taskId, workspaceId, signal);
      if (signal.aborted) return;
      taskStore.setDetailLoading(false);
      if (feed.visible && task.value && ["queued", "running"].includes(task.value.status))
        taskStore.connectDetailStream(taskId, workspaceId);
      await loadPlatformExecutionDetail(signal);
    } catch (error) {
      if (signal.aborted) return;
      const redirect = getRedirectTo(error);
      if (redirect) {
        router?.replace?.(redirect);
        return;
      }
      taskStore.setDetailError(getMessage(error, "任务详情加载失败"));
    } finally {
      if (!signal.aborted) taskStore.setDetailLoading(false);
    }
  }

  async function cancelTask() {
    if (!task.value || !group.value?.actions.includes("cancel") || group.value.jobId !== jobId.value) return;
    const current = group.value;
    taskStore.setDetailPendingAction("cancel");
    try {
      const result = await taskStore.cancelTask(task.value.id as TaskId, current.workspaceId);
      feed.changed(current.workspaceId);
      if (current.jobId !== jobId.value || current.workspaceId !== feed.workspaceId) return;
      notify.success(getMessage(result, "已请求取消任务"));
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router?.replace?.(redirect);
        return;
      }
      notify.error(getMessage(error, "取消任务失败"));
    } finally {
      taskStore.setDetailPendingAction("");
    }
  }

  async function retryTask() {
    if (!task.value || !group.value?.actions.includes("retry") || group.value.jobId !== jobId.value) return;
    const current = group.value;
    taskStore.setDetailPendingAction("retry");
    try {
      const result = await taskStore.retryTask(task.value.id as TaskId, current.workspaceId);
      feed.changed(current.workspaceId);
      if (current.jobId !== jobId.value || current.workspaceId !== feed.workspaceId) return;
      notify.success(getMessage(result, "重试任务已提交"));
      await router?.replace?.("/tasks");
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router?.replace?.(redirect);
        return;
      }
      notify.error(getMessage(error, "重试任务失败"));
    } finally {
      taskStore.setDetailPendingAction("");
    }
  }

  async function openArticle() {
    if (!article.value?.id) return;
    const sessionValue = asRecord(shellSession ? unref(shellSession) : null);
    const activeAccount = asRecord(sessionValue["activeAccount"]);
    if (taskAccount.value?.["id"] && activeAccount["id"] !== taskAccount.value["id"]) {
      try {
        await switchAccount(taskAccount.value.id as TaskId);
      } catch (error) {
        notify.error(getMessage(error, "切换到关联公众号失败"));
        return;
      }
      await refreshShellSession();
      await router?.push?.(articleEditPath(article.value.id));
      return;
    }
    router?.push?.(articleEditPath(article.value.id));
  }

  const requested = ref(0);
  watch(
    [jobId, () => feed.memberKey, () => feed.denied || unavailable.value, requested],
    ([id, scope, denied], _, onCleanup) => {
      closeStream();
      taskStore.resetDetailState();
      jobDetail.value = null;
      commandDetail.value = null;
      jobDetailError.value = "";
      if (!id || !scope || denied) {
        taskStore.setDetailLoading(false);
        taskStore.setDetailError("任务不存在或已无权查看");
        return;
      }
      const controller = new AbortController();
      onCleanup(() => controller.abort());
      void load(id, feed.workspaceId, controller.signal);
    },
    { immediate: true }
  );
  watch(
    () => feed.visible,
    (visible) => {
      if (!visible) closeStream();
      else if (task.value && !feed.denied && ["queued", "running"].includes(task.value.status))
        taskStore.connectDetailStream(jobId.value, feed.workspaceId);
    }
  );
  watch(() => task.value?.status, (status, previous) => {
    if (!status || !previous || !["queued", "running"].includes(previous) || ["queued", "running"].includes(status)) return;
    closeStream();
    feed.changed(feed.workspaceId);
  });
  onBeforeUnmount(() => {
    closeStream();
    taskStore.resetDetailState();
  });

  function refreshDetail() {
    requested.value++;
    reload();
    void feed.refresh();
  }

  return {
    jobId,
    group,
    groupError,
    refreshDetail,
    agentEventColor,
    agentEventLabel,
    agentRuntime,
    agentToolLabel,
    agentTrace,
    article,
    articleHumanizer,
    cancelTask,
    canViewTaskData,
    draftReview,
    formatTraceTime,
    jobArtifacts,
    jobDetailError,
    jobEvents,
    openArticle,
    partialContent,
    platformCommand,
    platformJob,
    prettyInput,
    prettyOutput,
    qualityLoop,
    retryTask,
    state,
    task,
    taskAccount,
    taskStatusColor,
  };
}
