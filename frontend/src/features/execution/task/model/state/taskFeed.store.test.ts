import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createPinia, setActivePinia } from "pinia";
import { createApp, h, nextTick, reactive, type App } from "vue";
import { getTaskOverview, type TaskChange, type TaskOverview } from "../../api/task-feed.api";
import { appMessage } from "@/shared/lib/notification";
import { useTaskFeedStore } from "./taskFeed.store";
import { useWorkspaceTasks } from "../runtime/useWorkspaceTasks";

vi.mock("../../api/task-feed.api", () => ({ getTaskOverview: vi.fn() }));
vi.mock("@/shared/lib/notification", () => ({ appMessage: { success: vi.fn(), warning: vi.fn() } }));
vi.mock("@/features/shell", () => ({ useShellStore: () => ({ session }) }));
vi.mock("vue-router", () => ({ useRoute: () => route }));

const session = reactive({
  user: { id: "51" },
  activeWorkspaceId: "42",
  permissions: ["execution.read"],
  authenticated: true,
  memberRole: "owner",
});
const route = { path: "/dashboard", query: {} as Record<string, string> };
const read = vi.mocked(getTaskOverview);
const event: TaskChange = {
  bucket: "attention",
  jobId: "109",
  jobIds: ["109", "111"],
  groupKey: "plan:1",
  version: "v1",
  category: "publish",
  locator: {
    commandId: null,
    itemId: null,
    candidateBodyId: null,
    targetId: "101",
    planId: "1",
    retryOfCommandId: null,
  },
};

function deferredOverview() {
  let resolve!: (value: TaskOverview) => void;
  const promise = new Promise<TaskOverview>((accept) => {
    resolve = accept;
  });
  return { promise, resolve };
}

function snapshot(fields: Partial<TaskOverview> = {}): TaskOverview {
  return {
    workspaceId: "42",
    revision: "abc",
    asOf: "2026-12-20T01:23:45",
    inFlight: true,
    changes: [],
    counts: { all: 10, active: 9, attention: 1, ended: 0, recent: 0 },
    active: [],
    attention: [],
    recent: [],
    related: [],
    ...fields,
  };
}

let feed: ReturnType<typeof useTaskFeedStore>;
let app: App | undefined;
function mount() {
  const pinia = createPinia();
  app = createApp({
    setup() {
      feed = useWorkspaceTasks();
      return () => h("div");
    },
  });
  app.use(pinia).mount(document.createElement("div"));
}
async function settle() {
  await vi.advanceTimersByTimeAsync(0);
  await nextTick();
}

beforeEach(() => {
  vi.useFakeTimers();
  vi.clearAllMocks();
  vi.spyOn(document, "hasFocus").mockReturnValue(true);
  read.mockReset().mockResolvedValue(snapshot());
  window.localStorage.clear();
  route.path = "/dashboard";
  route.query = {};
  setActivePinia(createPinia());
  feed = useTaskFeedStore();
});
afterEach(() => {
  app?.unmount();
  app = undefined;
  feed.bind("", "");
  vi.restoreAllMocks();
  vi.useRealTimers();
});

describe("工作台任务速览", () => {
  it("受理信号合并，首次不弹旧结果，计数来自所有任务组", async () => {
    const pending = deferredOverview();
    read.mockReturnValueOnce(pending.promise);
    feed.bind("42", "51");
    feed.changed("42");
    feed.showPanel();
    feed.changed("42");
    feed.closePanel();
    expect(read).toHaveBeenCalledTimes(1);
    pending.resolve(snapshot({ changes: [event] }));
    await settle();
    expect(read).toHaveBeenCalledTimes(2);
    expect(read.mock.calls[1]?.slice(0, 2)).toEqual(["42", "2026-12-20T01:23:45"]);
    expect(feed.counts?.active).toBe(9);
    expect(feed.open).toBe(false);
    expect(feed.overview?.changes).toEqual([]);
  });

  it("切空间终止旧请求、清空定位与筛选，迟到响应不能覆盖新空间", async () => {
    const pending = deferredOverview();
    read.mockReturnValueOnce(pending.promise).mockResolvedValueOnce(snapshot({ workspaceId: "77", revision: "new" }));
    feed.bind("42", "51");
    feed.showPanel("109");
    feed.historyPath = "/tasks?keyword=old";
    feed.cursors.push("44");
    feed.bind("77", "51");
    expect(read.mock.calls[0]?.[2].aborted).toBe(true);
    await settle();
    pending.resolve(snapshot({ asOf: "2026-12-21T10:00" }));
    await settle();
    expect(feed.revision).toBe("new");
    expect(feed.selectedJobId).toBe("");
    expect(feed.historyPath).toBe("");
    expect(feed.cursors).toEqual([]);
    expect(feed.open).toBe(false);
    feed.bind("", "");
    expect(feed.overview).toBeNull();
    expect(vi.getTimerCount()).toBe(0);
  });

  it("在途 5 秒、空闲 60 秒，后台暂停，恢复先取无历史提醒的快照", async () => {
    read.mockResolvedValueOnce(snapshot()).mockResolvedValue(snapshot({ inFlight: false }));
    feed.bind("42", "51");
    await vi.advanceTimersByTimeAsync(4999);
    expect(read).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(5000);
    expect(read).toHaveBeenCalledTimes(2);
    await vi.advanceTimersByTimeAsync(55001);
    expect(read).toHaveBeenCalledTimes(3);
    feed.setVisible(false);
    await vi.advanceTimersByTimeAsync(120000);
    expect(read).toHaveBeenCalledTimes(3);
    feed.setVisible(true);
    await settle();
    expect(read.mock.calls[3]?.[1]).toBeUndefined();
  });

  it("断网退避并保留上次快照，恢复无补弹，撤权立即清空", async () => {
    read
      .mockResolvedValueOnce(snapshot())
      .mockRejectedValueOnce(new Error("offline"))
      .mockRejectedValueOnce(new Error("offline"))
      .mockResolvedValueOnce(snapshot({ changes: [event] }))
      .mockRejectedValueOnce({ code: 12001 });
    feed.bind("42", "51");
    await settle();
    await feed.refresh();
    expect(feed.error).toContain("中断");
    expect(feed.counts?.all).toBe(10);
    await vi.advanceTimersByTimeAsync(14999);
    expect(read).toHaveBeenCalledTimes(3);
    await vi.advanceTimersByTimeAsync(1);
    expect(read.mock.calls[3]?.[1]).toBeUndefined();
    expect(feed.overview?.changes).toEqual([]);
    expect(feed.error).toBe("");
    feed.showPanel("109");
    await settle();
    expect(feed.denied).toBe(true);
    expect(feed.counts).toBeUndefined();
    expect(feed.selectedJobId).toBe("");
  });

  it("只按原编号显示作品进度，同作品的待核对优先，查不到原命令时不猜测", async () => {
    read.mockResolvedValue(
      snapshot({
        related: [
          { itemId: "9", commandId: "1", jobId: "11", stageLabel: "已排队", bucket: "active" },
          { itemId: "9", commandId: "2", jobId: "12", stageLabel: "需核对", bucket: "attention" },
        ],
      })
    );
    feed.bind("42", "51");
    await settle();
    expect(feed.related("9")?.jobId).toBe("12");
    expect(feed.related("9", "1")?.jobId).toBe("11");
    expect(feed.related("9", "3")).toBeUndefined();
    expect(feed.related(null)).toBeUndefined();
  });

  it("按结果版本合并前台提醒，重建布局后只显示新结果，不写入作品信息", async () => {
    const changes = [
      event,
      { ...event, version: "v2", groupKey: "command:33", category: "article", bucket: "ended" },
    ] satisfies TaskChange[];
    read.mockResolvedValue(snapshot({ changes }));
    mount();
    await settle();
    expect(appMessage.warning).not.toHaveBeenCalled();
    await feed.refresh();
    await settle();
    expect(appMessage.warning).toHaveBeenCalledWith(
      expect.objectContaining({ content: "1 项发布待处理，1 项创作已完成" })
    );
    await feed.refresh();
    await settle();
    app?.unmount();
    mount();
    await settle();
    await feed.refresh();
    await settle();
    expect(appMessage.warning).toHaveBeenCalledTimes(1);
    const saved = window.localStorage.getItem(window.localStorage.key(0)!);
    expect(JSON.parse(saved!)).toEqual(["v1", "v2"]);
    read.mockResolvedValueOnce(snapshot({ changes: [{ ...event, version: "v3" }] }));
    await feed.refresh();
    await settle();
    expect(appMessage.warning).toHaveBeenCalledTimes(2);
  });

  it("当用户已打开同一发布计划中另一个目标时就地更新，不重复提醒", async () => {
    route.path = "/tasks/detail";
    route.query["jobId"] = "111";
    read.mockResolvedValue(snapshot({ changes: [event] }));
    mount();
    await settle();
    await feed.refresh();
    await settle();
    expect(appMessage.warning).not.toHaveBeenCalled();
    route.path = "/dashboard";
    await feed.refresh();
    await settle();
    expect(appMessage.warning).not.toHaveBeenCalled();
  });
});
