import {
  buildCommandIdempotencyKey,
  commandJson,
  confirmCommandForExecution,
  createCommand,
  resolveCommandContext,
} from "@/features/execution/command";
import type { PlatformId } from "@/features/execution/command";

type AigcCommandPayload = Record<string, unknown>;

export async function createConfirmedAigcCommand(
  sessionLike: unknown,
  commandType: string,
  idempotencyPrefix: string,
  requestPayload: AigcCommandPayload,
  metaPayload: AigcCommandPayload = {}
): Promise<PlatformId> {
  const commandContext = resolveCommandContext(sessionLike);
  if (!commandContext) {
    throw new Error("缺少工作空间上下文，无法执行 AIGC 动作");
  }
  const command = await createCommand({
    ...commandContext,
    commandType,
    commandSource: "web",
    idempotencyKey: buildCommandIdempotencyKey(idempotencyPrefix),
    riskLevel: "normal",
    requiresConfirmation: false,
    requestJson: commandJson(requestPayload),
    policySnapshotJson: commandJson({ costControl: "quotaReservation" }),
    metaJson: commandJson({
      commandEntry: "content.aigc",
      ...metaPayload,
    }),
  });
  const executableCommand = await confirmCommandForExecution(commandContext, command, {
    decisionSource: "aigcUserAction",
    ...requestPayload,
  });
  return executableCommand.commandId;
}
