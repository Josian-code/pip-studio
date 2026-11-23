type TailConfig = {
  followEnabled: boolean;
  riskMode: "auto" | "on" | "off";
  followText: string;
  riskText: string;
};

type ParsedTailConfig = {
  cleanedNotes: string;
  config: TailConfig;
};

export function defaultTailConfig(): TailConfig {
  return {
    followEnabled: false,
    riskMode: "auto",
    followText: "",
    riskText: "",
  };
}

export function parseTailConfigFromNotes(value: unknown): ParsedTailConfig {
  const raw = String(value || "");
  const config = defaultTailConfig();
  const cleanedLines = [];
  const pattern =
    /^\s*(自动追加关注提示|文末关注提示|关注提示文案|文末关注文案|自动追加风险提示|文末风险提示|风险提示文案|文末风险文案)\s*[:：=]\s*(.*?)\s*$/;
  for (const rawLine of raw.split("\n")) {
    const match = rawLine.match(pattern);
    if (!match) {
      cleanedLines.push(rawLine.replace(/\s+$/, ""));
      continue;
    }
    const key = match[1];
    const normalized = String(match[2] || "")
      .trim()
      .toLowerCase();
    const originalValue = String(match[2] || "").trim();
    if (key === "自动追加关注提示" || key === "文末关注提示") {
      if (["开", "开启", "是", "显示", "保留", "1", "true", "on", "yes"].includes(normalized)) {
        config.followEnabled = true;
      } else if (["关", "关闭", "否", "隐藏", "去掉", "0", "false", "off", "no"].includes(normalized)) {
        config.followEnabled = false;
      } else { cleanedLines.push(rawLine); }
      continue;
    }
    if (key === "自动追加风险提示" || key === "文末风险提示") {
      if (["开", "开启", "是", "显示", "保留", "1", "true", "on", "yes"].includes(normalized)) {
        config.riskMode = "on";
      } else if (["关", "关闭", "否", "隐藏", "去掉", "0", "false", "off", "no"].includes(normalized)) {
        config.riskMode = "off";
      } else if (["自动", "默认", "auto"].includes(normalized)) {
        config.riskMode = "auto";
      } else { cleanedLines.push(rawLine); }
      continue;
    }
    if (key === "关注提示文案" || key === "文末关注文案") {
      config.followText = originalValue;
      continue;
    }
    if (key === "风险提示文案" || key === "文末风险文案") {
      config.riskText = originalValue;
    }
  }
  return {
    cleanedNotes: cleanedLines.join("\n").trim(),
    config,
  };
}

export function composeNotesWithTailConfig(notes: unknown, config: TailConfig): string {
  const blocks = [];
  const cleanedNotes = String(notes || "").trim();
  if (cleanedNotes) {
    blocks.push(cleanedNotes);
  }
  blocks.push(`自动追加关注提示: ${config.followEnabled ? "开" : "关"}`);
  blocks.push(`自动追加风险提示: ${config.riskMode === "on" ? "开" : config.riskMode === "off" ? "关" : "自动"}`);
  if (String(config.followText || "").trim()) {
    blocks.push(`关注提示文案: ${String(config.followText || "").trim()}`);
  }
  if (String(config.riskText || "").trim()) {
    blocks.push(`风险提示文案: ${String(config.riskText || "").trim()}`);
  }
  return blocks.join("\n").trim();
}
