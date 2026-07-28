import type { TaskAgentRuntime, TaskAgentTraceEvent, TaskDraftReview, TaskOutput, TaskQualityLoop } from "../api";

interface TaskJsonRecord {
  [key: string]: unknown;
}

function isRecord(value: unknown): value is TaskJsonRecord {
  return Boolean(value && typeof value === "object" && !Array.isArray(value));
}

function asRecord(value: unknown): TaskJsonRecord {
  return isRecord(value) ? value : {};
}

function arrayValue(value: unknown): unknown[] {
  return Array.isArray(value) ? value : [];
}

function toLowerCamelCase(key: string) {
  return key.replace(/_([a-z0-9])/g, (_, letter: string) => letter.toUpperCase());
}

function camelizeDeep<T>(value: T): T {
  if (Array.isArray(value)) {
    return value.map((item) => camelizeDeep(item)) as T;
  }
  if (!isRecord(value)) {
    return value;
  }
  return Object.entries(value).reduce<TaskJsonRecord>((result, [key, current]) => {
    result[toLowerCamelCase(key)] = camelizeDeep(current);
    return result;
  }, {}) as T;
}

export function parseTaskJsonRecord(value: unknown): TaskJsonRecord {
  if (isRecord(value)) return value;
  if (typeof value !== "string" || !value.trim()) return {};
  try {
    const parsed = JSON.parse(value);
    return isRecord(parsed) ? parsed : {};
  } catch {
    return {};
  }
}

function normalizeAgentTraceEvent(event: unknown): TaskAgentTraceEvent {
  const payload = camelizeDeep(asRecord(event)) as TaskAgentTraceEvent;
  return {
    ...payload,
    nextAction: String(payload.nextAction || ""),
    outputKeys: arrayValue(payload.outputKeys).map((item) => String(item)),
  };
}

function normalizeAgentRuntime(value: unknown, stage = ""): TaskAgentRuntime | null {
  const runtime = camelizeDeep(asRecord(value)) as TaskAgentRuntime;
  if (!Object.keys(runtime).length && !stage) return null;
  return {
    ...runtime,
    nextAction: String(runtime.nextAction || stage),
  };
}

function normalizeQualityLoop(value: unknown): TaskQualityLoop | null {
  const payload = camelizeDeep(asRecord(value)) as TaskQualityLoop;
  return Object.keys(payload).length ? payload : null;
}

function normalizeDraftReview(value: unknown): TaskDraftReview | null {
  const payload = camelizeDeep(asRecord(value)) as TaskDraftReview;
  return Object.keys(payload).length ? payload : null;
}

export function normalizeTaskOutput(value: unknown): TaskOutput {
  const payload = camelizeDeep(parseTaskJsonRecord(value)) as TaskJsonRecord;
  const stage = String(payload["stage"] || "");

  return {
    ...payload,
    agentRuntime: normalizeAgentRuntime(payload["agentRuntime"], stage),
    agentTrace: arrayValue(payload["agentTrace"]).map(normalizeAgentTraceEvent),
    draftReview: normalizeDraftReview(payload["draftReview"]),
    partialContent: String(payload["partialContent"] || ""),
    qualityLoop: normalizeQualityLoop(payload["qualityLoop"]),
    stage,
  } as TaskOutput;
}
