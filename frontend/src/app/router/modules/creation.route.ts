const ArticleEditorPage = () => import("@/pages/articles/edit/index.vue");
const NewArticlePage = () => import("@/pages/articles/new/index.vue");
const PublishPage = () => import("@/pages/publish/index.vue");
const StickerPostEditorPage = () => import("@/pages/stickers/edit/index.vue");
const StickerPostPage = () => import("@/pages/stickers/new/index.vue");

export const creationRoutes = [
  {
    path: "/articles/new",
    name: "NewArticle",
    component: NewArticlePage,
    meta: { creatorKeepAlive: true },
  },
  {
    path: "/articles/edit",
    name: "EditArticle",
    component: ArticleEditorPage,
  },
  {
    path: "/publish",
    name: "PublishPackage",
    component: PublishPage,
  },
  {
    path: "/stickers/new",
    name: "NewStickerPost",
    component: StickerPostPage,
    meta: { creatorKeepAlive: true },
  },
  {
    path: "/stickers/edit",
    name: "EditStickerPost",
    component: StickerPostEditorPage,
  },
];
