import { describe, expect, it } from "vitest";

import {
  isInternalSubscriptionChannelDescription,
  subscriptionChannelDescription,
} from "./subscription-channel-description";

describe("subscriptionChannelDescription", () => {
  it.each([
    "进入第一批批量连通性、Content-Type、XML 和更新时间验证。",
    "进入第二批验证；通过后加入系统 RSS 发现目录。",
    "待我方验证",
    "使用 fallback runtime 继续采集",
  ])("filters internal operations copy: %s", (description) => {
    expect(isInternalSubscriptionChannelDescription(description)).toBe(true);
  });

  it("keeps a user-facing channel description", () => {
    expect(
      subscriptionChannelDescription({
        channelDescription: "提供科技互联网类订阅内容。",
        channelName: "科技资讯",
        entryType: "executable_channel",
        platformName: "示例平台",
      })
    ).toBe("提供科技互联网类订阅内容。");
  });

  it("does not hide verification words that describe the subscribed content", () => {
    expect(isInternalSubscriptionChannelDescription("固件是否关闭验证")).toBe(false);
    expect(isInternalSubscriptionChannelDescription("需要真实邮箱验证")).toBe(false);
    expect(isInternalSubscriptionChannelDescription("滑动拼图验证码")).toBe(false);
  });

  it("replaces internal copy with a readable fixed-feed description", () => {
    expect(
      subscriptionChannelDescription({
        channelDescription: "进入第二批验证；通过后加入系统 RSS 发现目录。",
        channelName: "安全动态",
        entryType: "executable_channel",
        platformName: "示例平台",
      })
    ).toBe("示例平台的安全动态，提供最新订阅内容。");
  });

  it("describes parameterized templates without exposing validation state", () => {
    expect(
      subscriptionChannelDescription({
        channelDescription: "待我方验证",
        channelName: "用户动态",
        entryType: "route_template",
        platformName: "哔哩哔哩",
      })
    ).toBe("哔哩哔哩的用户动态订阅模板，填写必要参数后即可订阅。");
  });
});
