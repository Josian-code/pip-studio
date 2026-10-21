import { resolveLegacyCreationRoute } from "@/features/content/creation/model/legacy-creation-route";

const ArticleEditorPage = () => import("@/pages/articles/edit/index.vue");
const NewArticlePage = () => import("@/pages/articles/new/index.vue");
const PublishPage = () => import("@/pages/publish/index.vue");
const StickerPostEditorPage = () => import("@/pages/stickers/edit/index.vue");
const StickerPostPage = () => import("@/pages/stickers/new/index.vue");
const LegacyCreationRecoveryPage = () => import("@/pages/creation/legacy-recovery.vue");
const LegacySourceAdoptionPage = () => import("@/pages/creation/legacy-source.vue");
const LegacyCreationBlockedPage = () => import("@/pages/creation/legacy-blocked.vue");
const LegacyGalleryImportPage = () => import("@/pages/creation/gallery-import.vue");
const LegacyContentMigrationPage = () => import("@/pages/creation/migrate.vue");
const CreativeWorkspacePage = () => import("@/pages/creation/index.vue");
const PublishPlanPage = () => import("@/pages/publish/plan.vue");

/** 两条历史新建路径共用唯一裁决；坏输入绝不掉回旧收费页。 */
function legacyRedirect(query: Record<string, unknown>, contentType: "article" | "image") {
  const decision = resolveLegacyCreationRoute(query, contentType);
  return decision.kind === "blocked"
    ? { path: "/creation/legacy-blocked", query: { reason: decision.reason }, replace: true }
    : decision.location;
}

export const creationRoutes = [
  {
    path: "/creation/legacy-recovery",
    name: "LegacyCreationRecovery",
    component: LegacyCreationRecoveryPage,
  },
  {
    path: "/creation/legacy-source",
    name: "LegacySourceAdoption",
    component: LegacySourceAdoptionPage,
  },
  {
    path: "/creation/legacy-blocked",
    name: "LegacyCreationBlocked",
    component: LegacyCreationBlockedPage,
  },
  {
    path: "/creation/gallery-import",
    name: "LegacyGalleryImport",
    component: LegacyGalleryImportPage,
  },
  {
    path: "/creation/migrate",
    name: "LegacyContentMigration",
    component: LegacyContentMigrationPage,
  },
  {
    path: "/creation",
    name: "CreativeWorkspace",
    component: CreativeWorkspacePage,
  },
  {
    path: "/articles/new",
    name: "NewArticle",
    component: NewArticlePage,
    meta: { creatorKeepAlive: true },
    beforeEnter: (to: { query: Record<string, unknown> }) => legacyRedirect(to.query, "article"),
  },
  {
    path: "/articles/edit",
    name: "EditArticle",
    component: ArticleEditorPage,
    beforeEnter: (to: { query: Record<string, unknown> }) => legacyRedirect(to.query, "article"),
  },
  {
    path: "/publish",
    name: "PublishPackage",
    component: PublishPage,
  },
  {
    path: "/publish/plan",
    name: "PublishPlan",
    component: PublishPlanPage,
  },
  {
    path: "/stickers/new",
    name: "NewStickerPost",
    component: StickerPostPage,
    meta: { creatorKeepAlive: true },
    beforeEnter: (to: { query: Record<string, unknown> }) => legacyRedirect(to.query, "image"),
  },
  {
    path: "/stickers/edit",
    name: "EditStickerPost",
    component: StickerPostEditorPage,
    beforeEnter: (to: { query: Record<string, unknown> }) => legacyRedirect(to.query, "image"),
  },
];
