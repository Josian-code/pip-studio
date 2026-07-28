import { createApp, h } from "vue";
import { afterEach, describe, expect, it } from "vitest";

import AppDataTable from "./AppDataTable.vue";

describe("AppDataTable", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("keeps the table frame visible without skeleton rows while loading", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () =>
        h(AppDataTable, {
          columns: [
            { key: "name", title: "名称" },
            { key: "status", title: "状态" },
          ],
          loading: true,
          rows: [],
        }),
    });
    document.body.appendChild(host);
    app.mount(host);

    expect(host.querySelector(".app-data-table")?.getAttribute("aria-busy")).toBe("true");
    expect(host.querySelectorAll("th")).toHaveLength(2);
    expect(host.textContent).toContain("名称");
    expect(host.textContent).toContain("状态");
    expect(host.textContent).not.toContain("暂无数据");
    expect(host.querySelector(".app-skeleton")).toBeNull();
    expect(host.querySelector(".animate-pulse")).toBeNull();

    app.unmount();
  });
});
