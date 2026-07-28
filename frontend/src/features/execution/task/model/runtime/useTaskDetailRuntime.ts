import { computed, onBeforeUnmount, onMounted, ref, unref, watch } from "vue";
import { storeToRefs } from "pinia";
import type { RouteLocationRaw } from "vue-router";

import { switchAccount } from "@/features/account";
import { getCommandDetail } from "@/features/execution/command";
import { getJobDetail } from "@/features/execution";
import { appendQuery } from "@/shared/lib/query";
import { normalizeTaskOutput, parseTaskJsonRecord } from "../../lib/taskOutput";
import { useTaskStore } from "../state";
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

  async function loadPlatformExecutionDetail() {
    commandDetail.value = null;
    jobDetail.value = null;
    jobDetailError.value = "";
    const currentTask = task.value;
    const workspaceId = currentTask?.workspaceId;
    const jobId = currentTask?.jobId || currentTask?.id;
    if (!workspaceId || !jobId) return;
    try {
      jobDetail.value = await getJobDetail({ workspaceId, jobId });
      const commandId = currentTask?.commandId || jobDetail.value?.job?.commandId;
      if (commandId) {
        commandDetail.value = await getCommandDetail({ workspaceId, commandId });
      }
    } catch (error) {
      if (!hasTaskJobFacts(taskJob.value)) {
        jobDetailError.value = getMessage(error, "平台执行链路加载失败");
      }
    }
  }

  function closeStream() {
    taskStore.closeDetailStream();
  }

  function connectStream() {
    taskStore.connectDetailStream(routeTaskId(route));
  }

  async function load() {
    try {
      const taskId = routeTaskId(route);
      if (!taskId) return;
      await taskStore.loadTaskDetail(taskId);
      await loadPlatformExecutionDetail();
      await refreshShellSession();
      connectStream();
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router?.replace?.(redirect);
        return;
      }
      taskStore.setDetailError(getMessage(error, "任务详情加载失败"));
    } finally {
      taskStore.setDetailLoading(false);
    }
  }

  async function cancelTask() {
    if (!task.value) return;
    taskStore.setDetailPendingAction("cancel");
    try {
      const result = await taskStore.cancelTask(task.value.id as TaskId);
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
    if (!task.value) return;
    taskStore.setDetailPendingAction("retry");
    try {
      const result = await taskStore.retryTask(task.value.id as TaskId);
      const payload = asRecord(result);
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
      await router?.push?.(articleEditPath(article.value.id));
      return;
    }
    router?.push?.(articleEditPath(article.value.id));
  }

  watch(
    () => routeTaskId(route),
    () => {
      load();
    }
  );

  onMounted(load);
  onBeforeUnmount(closeStream);

  return {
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
