import type { CommandContext, CommandRecord, PlatformId } from "./types";

function isRecord(value: unknown): value is CommandRecord {
  return Boolean(value && typeof value === "object" && !Array.isArray(value));
}

function unwrapRefLike(value: unknown): unknown {
  return isRecord(value) && "value" in value ? value["value"] : value;
}

function platformId(value: unknown): PlatformId | null {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim()) return value.trim();
  return null;
}

export function resolveCommandContext(sessionLike: unknown): CommandContext | null {
  const session = unwrapRefLike(sessionLike);
  if (!isRecord(session)) return null;

  const activeWorkspace = isRecord(session["activeWorkspace"]) ? session["activeWorkspace"] : null;
  const firstWorkspace =
    Array.isArray(session["workspaces"]) && isRecord(session["workspaces"][0]) ? session["workspaces"][0] : null;
  const workspaceId = platformId(activeWorkspace?.["id"] ?? firstWorkspace?.["id"] ?? session["workspaceId"]);
  if (!workspaceId) return null;

  return {
    workspaceId,
    activePlatformAccountId: platformId(session["activePlatformAccountId"]),
  };
}

export function commandJson(value: unknown): string {
  try {
    return JSON.stringify(value ?? {});
  } catch {
    return "{}";
  }
}

export function buildCommandIdempotencyKey(prefix: string): string {
  const randomPart =
    typeof crypto !== "undefined" && "randomUUID" in crypto ? crypto.randomUUID() : Math.random().toString(36).slice(2);
  return `${prefix}:${Date.now()}:${randomPart}`.slice(0, 128);
}
