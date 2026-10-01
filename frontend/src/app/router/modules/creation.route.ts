import { resolveLegacyCreationRoute } from "@/features/content/creation/model/legacy-creation-route";

import ArticleEditorPage from "@/pages/articles/edit/index.vue";
import NewArticlePage from "@/pages/articles/new/index.vue";
import PublishPage from "@/pages/publish/index.vue";
import StickerPostEditorPage from "@/pages/stickers/edit/index.vue";
import StickerPostPage from "@/pages/stickers/new/index.vue";
import LegacyCreationRecoveryPage from "@/pages/creation/legacy-recovery.vue";
import LegacySourceAdoptionPage from "@/pages/creation/legacy-source.vue";
import LegacyCreationBlockedPage from "@/pages/creation/legacy-blocked.vue";
import LegacyGalleryImportPage from "@/pages/creation/gallery-import.vue";
import LegacyContentMigrationPage from "@/pages/creation/migrate.vue";
import CreativeWorkspacePage from "@/pages/creation/index.vue";
import PublishPlanPage from "@/pages/publish/plan.vue";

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
