import { confirmCommand } from "./api";
import { commandJson } from "./context";
import type { CommandContext, CommandResponse } from "./types";

function commandStatus(command: CommandResponse | null | undefined): string {
  return String(command?.status || "").trim();
}

export function isCommandAwaitingConfirmation(command: CommandResponse | null | undefined): boolean {
  const status = commandStatus(command);
  return status === "awaitingConfirmation" || status === "pendingConfirmation";
}

export async function confirmCommandForExecution(
  context: CommandContext,
  command: CommandResponse,
  decisionPayload: unknown
): Promise<CommandResponse> {
  if (!isCommandAwaitingConfirmation(command)) {
    return command;
  }
  const detail = await confirmCommand({
    workspaceId: context.workspaceId,
    commandId: command.commandId,
    decision: "confirmed",
    decisionJson: commandJson(decisionPayload),
  });
  return detail.command || command;
}
