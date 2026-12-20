import { apiGet, apiPostJson, apiStreamJson, type StreamRequestOptions } from "@/shared/api/request";
import type { NeutralTextSelection } from "@/features/content/rich-editor";

export type Provider = "agentscope" | "codex" | "claude" | "deepseek";
export interface Target {
  provider: Provider;
  deviceId: string | null;
}
export interface AssistantAction {
  label: string;
  primary?: boolean;
  command?: string;
  actionKey?: string;
  title?: string;
  articleId?: string;
  contentItemId?: string;
  hotspotItemId?: string;
  url?: string;
}
export interface CardEntry {
  id?: string;
  title?: string;
  desc?: string;
  summary?: string;
  tags?: string[];
  status?: string;
  time?: string;
  account?: string;
  actions?: AssistantAction[];
}
export interface AssistantCard extends CardEntry {
  kind: string;
  tone?: string;
  body?: string;
  items?: CardEntry[];
  rows?: CardEntry[];
  candidateId?: string;
  documentHash?: string;
  contentItemId?: string;
  baseItemVersion?: string;
  baseBodyId?: string;
  baseBodyHash?: string;
  original?: string;
  replacement?: string;
  adopted?: boolean;
  selection?: Selection;
}
export interface Agent {
  provider: Exclude<Provider, "agentscope">;
  version: string;
  status: "ready" | "missing" | "unauthorized" | "unverified" | "incompatible" | "error" | "disabled";
  model?: string;
}
export interface Device {
  deviceId: string;
  name: string;
  status: "pending" | "proposed" | "paired" | "expired" | "revoked";
  online: boolean;
  verification?: string;
  expiresAt: number;
  checkedAt?: number;
  lastSeenAt?: number;
  refreshing: boolean;
  agents: Agent[];
}
export interface Providers {
  installed: boolean;
  platformModel: string;
  platformSource: "managed" | "workspace" | "";
  devices: Device[];
}
export interface ChatQuote {
  hash: string;
  configuration: string;
  source: "managed" | "workspace";
  model: string;
  planner: string;
  maximumUnits: string;
  maximumCalls: number;
  notice: string;
  context: string;
}
export interface Session {
  sessionId: string | null;
  target: Target;
  title: string;
  version: number;
  updatedAt: string;
  status: string;
}
export interface Turn {
  id: string;
  sessionId?: string;
  session?: Session;
  requestId: string;
  turnSeq?: number;
  target: Target;
  deviceName?: string;
  usage?: string;
  modelLabel?: string;
  shortcut?: string | undefined;
  userMessage: string;
  assistantText: string;
  references: string[];
  status: string;
  cards: AssistantCard[];
  jobId?: string;
  progress?: string;
}
export interface Reference {
  kind: "idea" | "work" | "material" | "answer" | "excerpt" | "candidate";
  label: string;
  id: string;
  text: string;
}
export type Selection = NeutralTextSelection & {
  contentItemId: string;
  contentBodyId: string;
  expectedItemVersion: string;
  expectedBodyVersion: string;
  expectedBodyHash: string;
}
export interface SendPayload {
  workspaceId: string;
  sessionId: string | null;
  message: string;
  requestId: string;
  target: Target;
  contextRefs: Reference[];
  confirmed: boolean;
  rememberTarget: boolean;
  initialTarget?: Target;
  shortcut?: string | undefined;
  selection?: Selection | undefined;
  confirmedQuote?: string;
  sessionVersion?: number;
  editCommandId?: string;
  editScopeHash?: string;
}
export interface Pair {
  deviceId: string;
  code: string;
  expiresAt: number;
}
export type StreamFrame =
  | { type: "status" | "delta"; text: string }
  | { type: "accepted"; session: Session }
  | { type: "turn"; item: Turn; session?: Session }
  | { type: "error"; message: string; code?: number }
  | { type: "card"; card: AssistantCard }
  | { type: "done" };

const base = "/agent/assistant";
const connector = "/execution/device";

export function listConversations(workspaceId: string, offset = 0) {
  return apiGet<{ items: Session[]; preference: Session; hasMore: boolean }>(base + "/sessions", { query: { workspaceId, offset } });
}
export function savePreference(workspaceId: string, session: Session, target: Target) {
  return apiPostJson<Session>(base + "/preference/save", {
    workspaceId, sessionId: session.sessionId, version: session.version, target,
  });
}
export function getAssistantHistory(workspaceId: string, sessionId: string, beforeSeq?: number) {
  return apiGet<{ items: Turn[]; session: Session; hasMore: boolean }>(base + "/history", {
    query: { workspaceId, sessionId, limit: 20, ...(beforeSeq ? { beforeSeq } : {}) },
  });
}
export function clearAssistantHistory(workspaceId: string, sessionId: string) {
  return apiPostJson<{ deleted: number }>(base + "/clear", { workspaceId, sessionId });
}
export function getProviders(workspaceId: string) {
  return apiGet<Providers>(base + "/providers", { query: { workspaceId } });
}
export function pairDevice(workspaceId: string) {
  return apiPostJson<Pair>(connector + "/pair", { workspaceId });
}
export function updateDevice(workspaceId: string, deviceId: string, action: "refresh" | "confirm" | "revoke", verification?: string) {
  return apiPostJson<Device>(connector + "/" + action, { workspaceId, deviceId, verification });
}
export function getTurn(workspaceId: string, requestId: string) {
  return apiGet<Turn>(base + "/turn/detail", { query: { workspaceId, requestId } });
}
export function stopTurn(workspaceId: string, requestId: string) {
  return apiPostJson<Turn>(base + "/stop", { workspaceId, requestId });
}
export function quoteChat(payload: SendPayload) {
  return apiPostJson<ChatQuote>(base + "/quote", payload);
}
export function streamAssistant(payload: SendPayload, options: StreamRequestOptions) {
  return apiStreamJson(base + "/stream", payload, { timeoutMs: 180000, ...options });
}
