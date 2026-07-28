import { createApp, h, nextTick, type App } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import {
  listInspirationFollows,
  listInspirationSubscriptions,
} from "../api/inspiration.api";
import InspirationWorkspaceView from "./InspirationWorkspaceView.vue";

vi.mock("../api/inspiration.api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../api/inspiration.api")>()),
  listInspirationFollows: vi.fn(),
  listInspirationSubscriptions: vi.fn(),
}));

const listFollowsMock = vi.mocked(listInspirationFollows);
const listSubscriptionsMock = vi.mocked(listInspirationSubscriptions);

describe("InspirationWorkspaceView subscription layout", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    listFollowsMock.mockResolvedValue([
      {
        channelId: 71,
        followId: 801,
        followScene: "subscription",
        inspirationType: "social",
        key: "channel:71",
        name: "社交订阅",
        pinned: false,
        sortWeight: 0,
        targetId: 71,
        targetType: "channel",
        unreadCount: 2,
      },
    ]);
    listSubscriptionsMock.mockResolvedValue({
      hasMore: false,
      items: [],
    });
  });

  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("uses the hotlist workspace hierarchy without duplicate subscription entry points", async () => {
    const host = document.createElement("div");
    const pinia = createPinia();
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: "/ideas", component: { render: () => null } }],
    });
    setActivePinia(pinia);
    await router.push("/ideas?type=social&view=subscription");
    await router.isReady();

    const app: App = createApp({
      render: () => h(InspirationWorkspaceView),
    });
    app.use(pinia);
    app.use(router);
    document.body.appendChild(host);
    app.mount(host);
    await flushUi();

    try {
      await vi.waitFor(() => {
        expect(listFollowsMock).toHaveBeenCalled();
        expect(listSubscriptionsMock).toHaveBeenCalled();
      });
      expect(host.querySelector(".inspiration-workspace-head")).not.toBeNull();
      expect(host.querySelector(".inspiration-filter-panel")).not.toBeNull();
      expect(host.querySelector(".inspiration-workspace-tabs")).toBeNull();
      expect(host.textContent).toContain("社交媒体订阅");
      expect(host.textContent).not.toContain("系统推荐");
      expect(
        Array.from(host.querySelectorAll("button")).some(
          (button) => button.textContent?.trim() === "新增订阅"
        )
      ).toBe(false);
    } finally {
      app.unmount();
    }
  });
});

async function flushUi() {
  await Promise.resolve();
  await nextTick();
  await Promise.resolve();
  await nextTick();
}
