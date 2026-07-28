import { describe, expect, it } from "vitest";

import { getShellHeader } from "./header";

describe("getShellHeader", () => {
  it("uses the inspiration header for the discovery route", () => {
    expect(
      getShellHeader(
        {
          path: "/ideas/discover",
          query: { type: "image", mode: "trending" },
        },
        ""
      )
    ).toEqual({
      title: "灵感",
      desc: "查看平台热榜，关注频道并阅读订阅时间流。",
    });
  });
});
