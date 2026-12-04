import { onScopeDispose, ref, watch } from "vue";
import type { InspirationMedia, InspirationTargetId } from "../api";
import { getInspirationSubscriptionDetail } from "../api/subscription.api";

/** Load full media only when a preview is used. Keep the playable preview on lookup failure. */
export function useSubscriptionPreviewMedia(itemId: () => InspirationTargetId | undefined) {
  const completeMedia = ref<InspirationMedia[]>();
  let pending: Promise<void> | undefined;
  let request: AbortController | undefined;
  function cancel() {
    request?.abort();
    request = undefined;
    pending = undefined;
  }
  function reset() {
    cancel();
    completeMedia.value = undefined;
  }
  watch(itemId, reset, { flush: "sync" });
  onScopeDispose(reset);
  function load() {
    const id = itemId();
    if (!id || !/^[1-9]\d*$/.test(String(id)) || completeMedia.value) return;
    if (pending) return pending;
    const controller = new AbortController();
    request = controller;
    pending = getInspirationSubscriptionDetail(id, controller.signal).then(detail => {
      if (!controller.signal.aborted) completeMedia.value = detail.media;
    }).catch(() => undefined).finally(() => {
      if (request === controller) pending = undefined;
    });
    return pending;
  }
  return { completeMedia, load, cancel };
}
