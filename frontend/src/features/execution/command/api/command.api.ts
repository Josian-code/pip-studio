import { apiGet, apiPostJson } from "@/shared/api/request";
import type {
  CommandConfirmRequest,
  CommandCreateRequest,
  CommandDetailQuery,
  CommandDetailResponse,
  CommandResponse,
} from "../types";

/**
 * 创建一次受控业务意图。
 * @param payload Command 类型、上下文、风险和幂等信息。
 * @returns Command 创建结果，可能同步返回 Job 信息，会新增后端 Command 事实。
 */
export function createCommand(payload: CommandCreateRequest) {
  return apiPostJson<CommandResponse>("/execution/command/create", payload);
}

/**
 * 查询 Command 详情。
 * @param query Workspace 标识和 Command 标识。
 * @returns Command 当前状态、确认信息和关联 Job，不改变后端业务状态。
 */
export function getCommandDetail(query: CommandDetailQuery, signal?: AbortSignal) {
  return apiGet<CommandDetailResponse>("/execution/command/detail", { query, signal });
}

/**
 * 确认待执行的 Command。
 * @param payload Command 标识、确认动作和上下文。
 * @returns 确认后的 Command 详情，会推进后端 Command 状态。
 */
export function confirmCommand(payload: CommandConfirmRequest) {
  return apiPostJson<CommandDetailResponse>("/execution/command/confirm", payload);
}

/** 拒绝仍待确认的原命令，不撤销已经批准或执行的动作。 */
export function cancelCommand(payload: CommandDetailQuery) {
  return apiPostJson<CommandDetailResponse>("/execution/command/cancel", { ...payload, decision: "rejected", decisionJson: "{}" });
}
