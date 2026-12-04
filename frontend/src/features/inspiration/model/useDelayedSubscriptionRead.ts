import { onBeforeUnmount } from "vue";

interface ReadableSubscriptionItem {
  itemId: string | number;
  unread?: boolean | undefined;
}

/** 卡片悬停达到此时长后，才推进频道已读游标。 */
const SUBSCRIPTION_HOVER_READ_DELAY_MS = 800;

export function useDelayedSubscriptionRead<T extends ReadableSubscriptionItem>(
  onRead: (item: T) => void,
  delayMs = SUBSCRIPTION_HOVER_READ_DELAY_MS
) {
  let timer: number | undefined;
  const requested = new Set<string>();

  function cancelRead() {
    if (timer !== undefined) window.clearTimeout(timer);
    timer = undefined;
  }

  function scheduleRead(item: T) {
    const key = String(item.itemId);
    if (!item.unread || !key || key.startsWith("preview-") || requested.has(key)) return;
    cancelRead();
    timer = window.setTimeout(() => {
      timer = undefined;
      requested.add(key);
      onRead(item);
    }, delayMs);
  }

  onBeforeUnmount(cancelRead);

  return { cancelRead, scheduleRead };
}
