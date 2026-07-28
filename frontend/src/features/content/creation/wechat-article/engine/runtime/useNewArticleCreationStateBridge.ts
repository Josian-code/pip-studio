import { WORD_COUNT_OPTIONS } from "../../config";
import {
  useArticleCreationDerivedState,
  useArticleCreationState,
  useHotspotSelector,
} from "./useArticleCreationRuntime";
import type { ArticleCreationDerivedStateOptions, HotspotSelectorOptions } from "./articleCreationRuntimeTypes";

type ArticleCreationStreamState = ReturnType<typeof useArticleCreationState>["stream"];
type ArticleCreationStateBridgeOptions = HotspotSelectorOptions & ArticleCreationDerivedStateOptions;

export function useNewArticleCreationStateBridge(options: ArticleCreationStateBridgeOptions) {
  const { notify, shellSession } = options;
  const { form, hotspotLoadingMore, hotspotPageSize, hotspotPagination, payload, selectedAccountId, stream } =
    useArticleCreationState();
  const articleStream = stream as ArticleCreationStreamState;

  const hotspotSelector = useHotspotSelector({
    payload,
    form,
    pagination: hotspotPagination,
    loadingMore: hotspotLoadingMore,
    notify,
    pageSize: hotspotPageSize,
  } as HotspotSelectorOptions);
  const articleCreationDerivedState = useArticleCreationDerivedState({
    payload,
    form,
    shellSession,
    wordCountOptions: WORD_COUNT_OPTIONS,
  } as ArticleCreationDerivedStateOptions);

  return {
    applyHotspotPagination: hotspotSelector.applyHotspotPagination,
    applyHotspotSelection: hotspotSelector.applyHotspotSelection,
    loadInitialHotspots: hotspotSelector.loadInitialHotspots,
    applyTailChoicesFromAccount: articleCreationDerivedState.applyTailChoicesFromAccount,
    articleCreationDerivedState,
    form,
    hotspotSelectOptions: hotspotSelector.hotspotSelectOptions,
    hotspotSelector,
    payload,
    selectedAccountId,
    selectedHotspot: hotspotSelector.selectedHotspot,
    stream: articleStream,
  };
}
