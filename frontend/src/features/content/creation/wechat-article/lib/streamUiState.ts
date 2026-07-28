type StageOrder = Record<string, number>;

type StreamStepOptions = {
  completed?: boolean | undefined;
  failed?: boolean | undefined;
};

export function emptyStreamPreviewDocument(): string {
  return `
    <html lang="zh-CN">
      <body style="margin:0;background:#ffffff;"></body>
    </html>
  `;
}

export function blankStreamPreviewDocument(): string {
  return `
    <html lang="zh-CN">
      <body style="margin:0;background:#ffffff;"></body>
    </html>
  `;
}

export function streamStepClass(
  stageOrder: StageOrder,
  currentStage: string,
  key: string,
  options: StreamStepOptions = {}
) {
  const currentOrder = stageOrder[currentStage] ?? 0;
  const targetOrder = stageOrder[key] ?? 0;
  return {
    active: !options.completed && !options.failed && currentOrder === targetOrder,
    done: currentOrder > targetOrder || (options.completed && targetOrder <= currentOrder),
    failed: options.failed && key === "completed",
  };
}

export function statusTagColor(status: string): string {
  if (status === "completed") return "green";
  if (status === "running") return "processing";
  if (status === "queued") return "gold";
  if (status === "draft" || status === "saved") return "default";
  if (status === "canceled") return "default";
  return "red";
}
