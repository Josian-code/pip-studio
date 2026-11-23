const tailConfigPattern =
  /^\s*(自动追加关注提示|文末关注提示|关注提示文案|文末关注文案|自动追加风险提示|文末风险提示|风险提示文案|文末风险文案)\s*[:：=]\s*(.*?)\s*$/;

const truthyTailValues = ["开", "开启", "是", "显示", "保留", "1", "true", "on", "yes"];
const falsyTailValues = ["关", "关闭", "否", "隐藏", "去掉", "0", "false", "off", "no"];

export type TailConfig = {
  followEnabled: boolean;
  riskMode: string;
  followText: string;
  riskText: string;
};

type AccountWithNotes = {
  notes?: unknown | undefined;
} | null;

function isTailConfigLine(line: string): boolean {
  const match = line.match(tailConfigPattern);
  if (!match) return false;
  return match[1]!.endsWith("文案") || [...truthyTailValues, ...falsyTailValues,
    ...(match[1]!.includes("风险") ? ["自动", "默认", "auto"] : [])].includes(match[2]!.trim().toLowerCase());
}

/** 分离已有文末配置，其他写作要求与历史篇幅设置原样保留。 */
export function splitTailConfigNotes(value: unknown): { body: string; tail: string } {
  const lines = String(value ?? "").split("\n");
  return {
    body: lines.filter((line) => !isTailConfigLine(line)).join("\n").trim(),
    tail: lines.filter((line) => isTailConfigLine(line)).join("\n").trim(),
  };
}

/** 沿用账号备注的文末配置格式，使本次选项随 Brief 保存、冻结并进入生成要求。 */
export function writeTailConfigNotes(value: unknown, config: TailConfig): string {
  return [
    splitTailConfigNotes(value).body,
    `文末关注提示：${config.followEnabled ? "开启" : "关闭"}`,
    `关注提示文案：${config.followText.trim()}`,
    `文末风险提示：${config.riskMode === "on" ? "开启" : config.riskMode === "off" ? "关闭" : "自动"}`,
    `风险提示文案：${config.riskText.trim()}`,
  ].filter(Boolean).join("\n");
}

export function defaultTailConfig(): TailConfig {
  return {
    followEnabled: false,
    riskMode: "auto",
    followText: "",
    riskText: "",
  };
}

export function parseTailConfigFromNotes(value: unknown): TailConfig {
  const config = defaultTailConfig();
  String(value || "")
    .split("\n")
    .forEach((rawLine) => {
      const match = rawLine.match(tailConfigPattern);
      if (!match) return;
      const key = match[1];
      const normalized = String(match[2] || "")
        .trim()
        .toLowerCase();
      const originalValue = String(match[2] || "").trim();
      if (key === "自动追加关注提示" || key === "文末关注提示") {
        if (truthyTailValues.includes(normalized)) {
          config.followEnabled = true;
        } else if (falsyTailValues.includes(normalized)) {
          config.followEnabled = false;
        }
      } else if (key === "自动追加风险提示" || key === "文末风险提示") {
        if (truthyTailValues.includes(normalized)) {
          config.riskMode = "on";
        } else if (falsyTailValues.includes(normalized)) {
          config.riskMode = "off";
        } else if (["自动", "默认", "auto"].includes(normalized)) {
          config.riskMode = "auto";
        }
      } else if (key === "关注提示文案" || key === "文末关注文案") {
        config.followText = originalValue;
      } else if (key === "风险提示文案" || key === "文末风险文案") {
        config.riskText = originalValue;
      }
    });
  return config;
}

export function tailConfigFromAccount(account: AccountWithNotes): TailConfig {
  return parseTailConfigFromNotes(account?.notes || "");
}

export function normalizeTailBoolean(value: unknown, fallback = false): boolean {
  const normalized = String(value ?? "")
    .trim()
    .toLowerCase();
  if (truthyTailValues.includes(normalized)) return true;
  if (falsyTailValues.includes(normalized)) return false;
  if (typeof value === "boolean") return value;
  return Boolean(fallback);
}

export function normalizeTailRiskMode(value: unknown, fallback = "auto"): string {
  const normalized = String(value || "")
    .trim()
    .toLowerCase();
  return ["auto", "on", "off"].includes(normalized) ? normalized : fallback || "auto";
}
