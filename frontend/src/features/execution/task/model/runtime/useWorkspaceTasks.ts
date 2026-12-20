import { onBeforeUnmount, watch } from "vue";
import { useRoute } from "vue-router";
import { useEventListener } from "@vueuse/core";
import { useShellStore } from "@/features/shell";
import { appMessage } from "@/shared/lib/notification";
import { getStudioStorageJson, scopedStudioStorageKey, setStudioStorageJson } from "@/shared/lib/storage";
import type { TaskChange } from "../../api/task-feed.api";
import { useTaskFeedStore } from "../state/taskFeed.store";

/** 只保存不含标题和业务内容的提醒版本，限制跨标签去重历史的容量。 */
const REMINDER_LIMIT = 120;
/** 创作页可能同时带有多个业务定位键。 */
const COMMAND_KEYS = ["commandId", "editCommandId", "reviewCommandId", "analysisCommandId", "imageEditCommandId"];

export function taskNoticeText(changes: TaskChange[]) {
  const totals = new Map<string, number>();
  for (const item of changes) {
    const kind = item.category === "publish" ? "发布" : ["article", "image"].includes(item.category) ? "创作" : "任务";
    const label = kind + (item.bucket === "attention" ? "待处理" : "已完成");
    totals.set(label, (totals.get(label) ?? 0) + 1);
  }
  return Array.from(totals, ([label, count]) => count + " 项" + label).join("，");
}

/** 工作台布局挂载一次。切回前台先重新建立基线，跨页提醒不抢焦点。 */
export function useWorkspaceTasks() {
  const shell = useShellStore();
  const feed = useTaskFeedStore();
  const route = useRoute();
  let seen = new Set<string>();
  function syncVisibility() {
    feed.setVisible(document.visibilityState !== "hidden");
  }
  syncVisibility();
  useEventListener(document, "visibilitychange", syncVisibility);
  useEventListener(window, "online", () => void feed.refresh());
  useEventListener(window, "pageshow", syncVisibility);
  useEventListener(window, "pagehide", () => feed.setVisible(false));
  watch(
    () => {
      const { authenticated, activeWorkspaceId, user, permissions, memberRole } = shell.session;
      if (!authenticated || !activeWorkspaceId || !user?.["id"] || !permissions.includes("execution.read")) return "";
      return JSON.stringify([String(activeWorkspaceId), String(user["id"]), memberRole, [...permissions].sort()]);
    },
    (scope) => {
      seen = new Set();
      feed.bind(scope ? String(shell.session.activeWorkspaceId) : "", scope);
    },
    { immediate: true, flush: "sync" }
  );

  function viewing(item: TaskChange) {
    const { query, path } = route;
    const ownsJob = (value: unknown) =>
      typeof value === "string" && (item.jobId === value || item.jobIds?.includes(value));
    if (path === "/tasks" || (feed.open && (!feed.selectedJobId || ownsJob(feed.selectedJobId)))) return true;
    if (path === "/tasks/detail") return ownsJob(query["jobId"]);
    if (path === "/operation/analytics" && item.category === "operation") return true;
    if (path === "/publish/plan") return Boolean(item.locator.planId && item.locator.planId === query["planId"]);
    return (
      path === "/creation" &&
      (query["sourceJobId"] === item.jobId ||
        Boolean(item.locator.commandId && COMMAND_KEYS.some((key) => query[key] === item.locator.commandId)))
    );
  }

  watch(
    () => feed.overview,
    (snapshot) => {
      if (!snapshot?.changes.length || !document.hasFocus() || !feed.visible) return;
      const identity = feed.memberKey;
      const key = scopedStudioStorageKey("task-notices", {
        workspaceId: snapshot.workspaceId,
        userId: String(shell.session.user?.["id"]),
      });
      function present() {
        if (identity !== feed.memberKey || !feed.visible || !document.hasFocus() || !snapshot) return;
        const saved = getStudioStorageJson<unknown>(key);
        if (Array.isArray(saved)) for (const value of saved) if (typeof value === "string") seen.add(value);
        const changes = snapshot.changes.filter((item) => {
          if (seen.has(item.version)) return false;
          seen.add(item.version);
          return !viewing(item);
        });
        const recent = [...seen].slice(-REMINDER_LIMIT);
        seen = new Set(recent);
        try {
          setStudioStorageJson(key, recent);
        } catch {
          // 浏览器禁用存储时仍保留本标签去重。
        }
        if (changes.length) {
          const notify = changes.some((item) => item.bucket === "attention") ? appMessage.warning : appMessage.success;
          notify({ key: "workspace-task-results", content: taskNoticeText(changes) });
        }
      }
      if (navigator.locks) void navigator.locks.request(key, present).catch(present);
      else present();
    }
  );

  onBeforeUnmount(() => feed.bind("", ""));
  return feed;
}
