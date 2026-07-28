import { computed } from "vue";
import type { RouteLocationNormalizedLoaded } from "vue-router";

import { ARTICLE_CREATION_MODE_COPY } from "../../config";

export function useNewArticleRouteState(route: RouteLocationNormalizedLoaded) {
  const modeCopy = ARTICLE_CREATION_MODE_COPY;
  const articleCreationModeEntries = computed(() => Object.entries(modeCopy).filter(([key]) => key !== "manual"));
  const editingArticleId = computed(() => {
    const raw = route.query["contentItemId"];
    if (raw === undefined || raw === null || raw === "") return null;
    const parsed = Number(raw);
    return Number.isFinite(parsed) ? parsed : null;
  });
  const isEditingDraft = computed(() => Boolean(editingArticleId.value));

  return {
    articleCreationModeEntries,
    editingArticleId,
    isEditingDraft,
    modeCopy,
  };
}
