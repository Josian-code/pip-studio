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
