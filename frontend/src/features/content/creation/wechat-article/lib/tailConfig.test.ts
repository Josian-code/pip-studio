import { describe, expect, it } from "vitest";

import {
  defaultTailConfig,
  normalizeTailBoolean,
  normalizeTailRiskMode,
  parseTailConfigFromNotes,
  tailConfigFromAccount,
} from "./tailConfig";

describe("tailConfig", () => {
  it("keeps the default article tail config unchanged", () => {
    expect(defaultTailConfig()).toEqual({
      followEnabled: false,
      riskMode: "auto",
      followText: "",
      riskText: "",
    });
  });

  it("parses follow and risk choices from account notes aliases", () => {
    expect(
      parseTailConfigFromNotes(`
        文末关注提示：开启
        文末风险提示 = 关闭
        文末关注文案:  关注我，持续更新
        文末风险文案： 内容仅供参考
      `)
    ).toEqual({
      followEnabled: true,
      riskMode: "off",
      followText: "关注我，持续更新",
      riskText: "内容仅供参考",
    });

    expect(
      parseTailConfigFromNotes(`
        自动追加关注提示: 去掉
        自动追加风险提示: 默认
        未识别字段: yes
      `)
    ).toEqual({
      followEnabled: false,
      riskMode: "auto",
      followText: "",
      riskText: "",
    });
  });

  it("reads tail config from account notes and handles empty accounts", () => {
    expect(tailConfigFromAccount({ notes: "关注提示文案：保持关注" }).followText).toBe("保持关注");
    expect(tailConfigFromAccount(null)).toEqual(defaultTailConfig());
  });

  it("normalizes booleans with existing truthy, falsy, boolean, and fallback semantics", () => {
    expect(normalizeTailBoolean("YES")).toBe(true);
    expect(normalizeTailBoolean("隐藏", true)).toBe(false);
    expect(normalizeTailBoolean(true, false)).toBe(true);
    expect(normalizeTailBoolean(false, true)).toBe(false);
    expect(normalizeTailBoolean("unknown", true)).toBe(true);
    expect(normalizeTailBoolean("unknown", false)).toBe(false);
  });

  it("normalizes risk modes and preserves fallback behavior for invalid values", () => {
    expect(normalizeTailRiskMode("ON")).toBe("on");
    expect(normalizeTailRiskMode(" off ")).toBe("off");
    expect(normalizeTailRiskMode("auto")).toBe("auto");
    expect(normalizeTailRiskMode("unknown", "manual")).toBe("manual");
    expect(normalizeTailRiskMode("unknown", "")).toBe("auto");
  });
});
