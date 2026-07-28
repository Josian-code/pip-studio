import { createApp, h } from "vue";
import { afterEach, describe, expect, it } from "vitest";

import AppAlert from "./AppAlert.vue";

describe("AppAlert", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("renders a compact centered error alert with its status icon", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(AppAlert, {
        message: "灵感加载失败：资源不存在",
        showIcon: true,
        type: "error",
      }),
    });
    document.body.appendChild(host);
    app.mount(host);

    const alert = host.querySelector(".app-alert");
    expect(alert?.getAttribute("role")).toBe("alert");
    expect(alert?.classList.contains("app-alert--full-width")).toBe(false);
    expect(alert?.querySelector("svg")).not.toBeNull();
    expect(alert?.textContent).toContain("灵感加载失败：资源不存在");

    app.unmount();
  });

  it("only fills its parent when fullWidth is explicitly enabled", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(AppAlert, {
        fullWidth: true,
        message: "区块级异常",
        type: "warning",
      }),
    });
    document.body.appendChild(host);
    app.mount(host);

    expect(host.querySelector(".app-alert")?.classList.contains("app-alert--full-width")).toBe(true);

    app.unmount();
  });

  it("keeps multiline business errors behind an expandable detail section", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(AppAlert, {
        message: "保存失败\n标题不能为空\n渠道不能为空",
        showIcon: true,
        type: "error",
      }),
    });
    document.body.appendChild(host);
    app.mount(host);

    expect(host.querySelector(".app-alert-content > strong")?.textContent?.trim()).toBe("保存失败");
    expect(host.querySelector(".app-alert-details summary")?.textContent).toBe("查看详情");
    expect(Array.from(host.querySelectorAll(".app-alert-details li")).map((item) => item.textContent)).toEqual([
      "标题不能为空",
      "渠道不能为空",
    ]);

    app.unmount();
  });
});
