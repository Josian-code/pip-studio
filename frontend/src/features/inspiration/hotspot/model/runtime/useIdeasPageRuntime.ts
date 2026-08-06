import { onBeforeUnmount, reactive } from "vue";

import { useHotspotDetailRuntime } from "./useHotspotDetailRuntime";
import { useHotspotExpansionRuntime } from "./useHotspotExpansionRuntime";
import { useHotspotListRuntime } from "./useHotspotListRuntime";
import type {
  HotspotArticleReferenceAction,
  HotspotTrendRankScope,
} from "./useHotspotDetailRuntime";
import type {
  HotspotExpansionGenerateAction,
  HotspotExpansionSelectAction,
} from "./useHotspotExpansionRuntime";
import type { IdeasState } from "../types";
import {
  cleanId,
  createIdeasState,
  fallbackNotify,
  getErrorMessage,
  hasHotspotIdentity,
  hotspotIdentity,
  hotspotIdentityPayload,
  idMatches,
} from "./hotspot-runtime-support";
import type {
  IdeasChannelOption,
  IdeasDashboardStat,
  IdeasFilterOption,
  IdeasPageRuntimeOptions,
  IdeasRouteFilters,
  NotifyLike,
  RouterLike,
  RuntimeHotspotId,
} from "./hotspot-runtime-support";

export type {
  HotspotArticleReferenceAction,
  HotspotTrendRankScope,
} from "./useHotspotDetailRuntime";
export type {
  HotspotExpansionGenerateAction,
  HotspotExpansionSelectAction,
} from "./useHotspotExpansionRuntime";
export type {
  IdeasChannelOption,
  IdeasDashboardStat,
  IdeasFilterOption,
  IdeasPageRuntimeOptions,
  IdeasRouteFilters,
  NotifyLike,
  RouterLike,
  RuntimeHotspotId,
} from "./hotspot-runtime-support";
export { hotspotSortFilterKey, hotspotSortQueryValue } from "./useHotspotListRuntime";

export function useIdeasPageRuntime(options: IdeasPageRuntimeOptions = {}) {
  const state = reactive<IdeasState>(createIdeasState());
  const listRuntime = useHotspotListRuntime({
    ...options,
    notify: options.notify || fallbackNotify,
    state,
  });
  const notify: NotifyLike = options.notify || fallbackNotify;
  const hotspotDetailRuntime = useHotspotDetailRuntime({
    activeChannelId: listRuntime.activeChannelId,
    activePlatformId: listRuntime.activePlatformId,
    cleanId,
    errorMessage: getErrorMessage,
    hasIdentity: hasHotspotIdentity,
    identify: hotspotIdentity,
    identityPayload: hotspotIdentityPayload,
    notify,
    state,
  });
  const hotspotExpansionRuntime = useHotspotExpansionRuntime({
    cleanId,
    errorMessage: getErrorMessage,
    hasIdentity: hasHotspotIdentity,
    identify: hotspotIdentity,
    identityPayload: hotspotIdentityPayload,
    idsMatch: idMatches,
    notify,
    state,
  });

  onBeforeUnmount(() => {
    hotspotDetailRuntime.dispose();
    hotspotExpansionRuntime.dispose();
  });

  return {
    ...listRuntime,
    closeHotspotDetail: hotspotDetailRuntime.closeHotspotDetail,
    generateHotspotExpansion: hotspotExpansionRuntime.generateHotspotExpansion,
    loadHotspotSource: hotspotDetailRuntime.loadHotspotSource,
    ensureHotspotSourceContent: hotspotDetailRuntime.ensureHotspotSourceContent,
    openHotspotDetail: hotspotDetailRuntime.openHotspotDetail,
    openHotspotExpansion: hotspotExpansionRuntime.openHotspotExpansion,
    previewHotspotArticle: hotspotDetailRuntime.previewHotspotArticle,
    selectHotspotExpansionItem: hotspotExpansionRuntime.selectHotspotExpansionItem,
  };
}
