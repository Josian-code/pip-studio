const InspirationNewsAdminPage = () => import("@/pages/admin/inspiration/news/index.vue");
import {
  InspirationNewsAdminOverview,
  InspirationNewsAdminPlatforms,
  InspirationNewsAdminPlatformDetail,
  InspirationNewsAdminChannels,
  InspirationNewsAdminChannelDetail,
  InspirationNewsAdminChannelItemDetail,
  InspirationNewsAdminBatchDetail,
  InspirationNewsAdminRunDetail,
  InspirationNewsAdminHotspotDetail,
  InspirationNewsAdminSettings,
} from "@/features/inspiration/admin/ui";

export const inspirationAdminRoutes = [
  {
    path: "/admin/inspiration/news",
    name: "InspirationNewsAdmin",
    component: InspirationNewsAdminPage,
    meta: { requiresAdmin: true, title: "灵感资讯选题后台" },
    children: [
      { path: "", redirect: "/admin/inspiration/news/overview" },
      { path: "overview", name: "InspirationNewsAdminOverview", component: InspirationNewsAdminOverview, meta: { requiresAdmin: true, title: "运行总览 - 灵感资讯选题后台" } },
      { path: "platforms", name: "InspirationNewsAdminPlatforms", component: InspirationNewsAdminPlatforms, meta: { requiresAdmin: true, title: "平台管理 - 灵感资讯选题后台" } },
      { path: "platforms/:platformKey", name: "InspirationNewsAdminPlatformDetail", component: InspirationNewsAdminPlatformDetail, meta: { requiresAdmin: true, title: "平台详情 - 灵感资讯选题后台" } },
      { path: "channels", name: "InspirationNewsAdminChannels", component: InspirationNewsAdminChannels, meta: { requiresAdmin: true, title: "渠道管理 - 灵感资讯选题后台" } },
      { path: "channels/:channelId", name: "InspirationNewsAdminChannelDetail", component: InspirationNewsAdminChannelDetail, meta: { requiresAdmin: true, title: "渠道详情 - 灵感资讯选题后台" } },
      { path: "channels/:channelId/items/:itemId", name: "InspirationNewsAdminChannelItemDetail", component: InspirationNewsAdminChannelItemDetail, meta: { requiresAdmin: true, title: "渠道内容详情 - 灵感资讯选题后台" } },
      { path: "batches/:jobId", name: "InspirationNewsAdminBatchDetail", component: InspirationNewsAdminBatchDetail, meta: { requiresAdmin: true, title: "批量治理任务 - 灵感资讯选题后台" } },
      { path: "runs/:recordId", name: "InspirationNewsAdminRunDetail", component: InspirationNewsAdminRunDetail, meta: { requiresAdmin: true, title: "采集记录详情 - 灵感资讯选题后台" } },
      { path: "hotspots/:hotspotId", name: "InspirationNewsAdminHotspotDetail", component: InspirationNewsAdminHotspotDetail, meta: { requiresAdmin: true, title: "热点详情 - 灵感资讯选题后台" } },
      { path: "settings", name: "InspirationNewsAdminSettings", component: InspirationNewsAdminSettings, meta: { requiresAdmin: true, title: "系统配置 - 灵感资讯选题后台" } },
    ],
  },
];
