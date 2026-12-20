import type { LocationQuery, LocationQueryValue } from "vue-router";

import { appendQuery } from "@/shared/lib/query";

type RouteValue = LocationQueryValue | LocationQueryValue[] | string | string[] | null | undefined;

type ShellRoute = {
  path: string;
  query?: LocationQuery | Record<string, RouteValue> | undefined;
  params?: Record<string, RouteValue> | undefined;
};

export type ShellHeader = {
  title: string;
  desc: string;
  backTo?: string | undefined;
};

export function getSettingsNavKey(route: ShellRoute): string {
  const query = route.query || {};
  const section = String(query["section"] || "");
  if (["accounts", "channels"].includes(section) || query["accountId"] || query["mode"] === "new") {
    return appendQuery("/settings", { section: "accounts" });
  }
  if (section === "models") {
    return appendQuery("/settings", { section: "models" });
  }
  return appendQuery("/settings", { section: "profile" });
}

export function getShellHeader(route: ShellRoute, settingsNavKey: string): ShellHeader {
  const path = route.path;
  const contentItemId = route.query?.["contentItemId"];
  if (path.startsWith("/admin")) {
    return { title: "资讯选题后台", desc: "维护灵感平台、渠道、采集状态和系统运行配置。" };
  }
  if (path === "/publish") {
    const readOnly = route.query?.["mode"] === "view";
    return {
      title: readOnly ? "发布详情" : "确认标题与封面",
      desc: readOnly ? "查看草稿箱提交结果、封面和历史记录。" : "确认标题、摘要、封面和公众号配置后发送到草稿箱。",
      backTo: readOnly
        ? appendQuery("/publish", { section: "records" })
        : contentItemId
          ? appendQuery("/articles/edit", { contentItemId: String(contentItemId) })
          : "/drafts",
    };
  }
  if (path === "/articles/edit" || (path === "/articles/new" && route.query?.["contentItemId"])) {
    return { title: "公众号文章编辑", desc: "编辑正文、调整组件、保存草稿并进入发布确认。", backTo: "/articles/new" };
  }
  if (path === "/articles/new") {
    return { title: "公众号文章", desc: "选择创作入口，设置素材和模板，生成或新建公众号文章。" };
  }
  if (path === "/stickers/new") {
    return { title: "公众号贴图", desc: "把热点、主题、链接或资料生成图片轮播和短配文。" };
  }
  if (path === "/stickers/edit") {
    return { title: "公众号贴图编辑", desc: "确认内容规划、生成图片、编辑配文并发布草稿。", backTo: "/stickers/new" };
  }
  if (path.startsWith("/ideas")) {
    return { title: "灵感", desc: "查看平台热榜，关注频道并阅读订阅时间流。" };
  }
  if (path.startsWith("/drafts") && route.query?.["tool"] === "ai-reducer") {
    return { title: "降低 AI 味道", desc: "选择已有草稿，进行自然化修订、检测和降 AIGC 处理。" };
  }
  if (path.startsWith("/drafts")) {
    return { title: "我的作品", desc: "管理公众号文章和公众号贴图草稿。" };
  }
  if (path === "/operation/overview") {
    return { title: "运营总览", desc: "查看各平台的发布节奏、作品分类和账号表现。" };
  }
  if (path === "/operation/analytics") {
    return { title: "数据复盘", desc: "按作品和账号对照各平台表现。" };
  }
  if (path.startsWith("/tasks/")) {
    return { title: "任务详情", desc: "查看任务状态、运行日志和可执行操作。", backTo: "/tasks" };
  }
  if (path.startsWith("/tasks")) {
    return { title: "我的任务", desc: "查看当前空间的创作、发布和其他任务。" };
  }
  if (path.startsWith("/materials")) {
    return { title: "素材模板", desc: "管理模板、组件包、封面风格和素材资产。" };
  }
  if (path.startsWith("/settings") && settingsNavKey.includes("accounts")) {
    return { title: "账号配置", desc: "维护公众号身份、公众号贴图默认值和发布凭证。" };
  }
  if (path.startsWith("/settings") && settingsNavKey.includes("models")) {
    return { title: "模型配置", desc: "配置模型、提示词偏好和生成能力。" };
  }
  if (path.startsWith("/settings")) {
    return { title: "我的账户", desc: "管理个人资料、订阅、安全、设备和邀请。" };
  }
  if (path.startsWith("/dashboard")) {
    return { title: "今日工作台", desc: "查看灵感、作品和待处理事项。" };
  }
  return { title: "Pip Studio", desc: "内容生产工作台。" };
}
