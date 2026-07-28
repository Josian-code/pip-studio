export interface PublishCoverTaskPayload {
  task?: {
    message?: string | null | undefined;
    status?: string | null | undefined;
    [key: string]: unknown;
  } | null;
  [key: string]: unknown;
}

const DEFAULT_COVER_TASK_FAILURE_MESSAGE = "AI 封面生成失败";

export function resolvePublishCoverTaskState(taskPayload?: PublishCoverTaskPayload | null) {
  const task = taskPayload?.task || {};
  const status = String(task.status || "");
  const failed = status === "failed" || status === "canceled";

  return {
    completed: status === "completed",
    failed,
    failureMessage: failed ? task.message || DEFAULT_COVER_TASK_FAILURE_MESSAGE : "",
    status,
  };
}
