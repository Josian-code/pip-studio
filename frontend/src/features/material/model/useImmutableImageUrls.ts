import { onScopeDispose } from "vue";
import { readImmutableImage } from "../api/immutable-image.api";
import type { ImmutableImageReference } from "../api/immutable-image.api";

/** 同一宿主的重复图片共享一个短期 URL，最后一个展示者释放时撤销；不进入 store 或持久缓存。 */
export function useImmutableImageUrls() {
  const entries = new Map<
    string,
    { controller: AbortController; url: string; result: Promise<string>; users: number }
  >();
  let disposed = false;

  function acquire(image: ImmutableImageReference) {
    if (disposed) throw new Error("图片展示已关闭。");
    const key = JSON.stringify(image);
    let entry = entries.get(key);
    if (!entry) {
      const controller = new AbortController();
      const created = { controller, url: "", users: 0, result: Promise.resolve("") };
      created.result = readImmutableImage(image, controller.signal)
        .then((blob) => {
          if (disposed || controller.signal.aborted) throw new Error("图片读取已取消。");
          created.url = URL.createObjectURL(blob);
          return created.url;
        })
        .catch((reason: unknown) => {
          // 失败不作为缓存事实；其他展示者仍可持有旧租约，新的手动重读必须能发起新请求。
          if (entries.get(key) === created) entries.delete(key);
          throw reason;
        });
      entries.set(key, created);
      entry = created;
    }
    entry.users++;
    let released = false;
    return {
      width: image.width,
      height: image.height,
      url: entry.result,
      release() {
        if (released) return;
        released = true;
        entry.users--;
        if (entry.users === 0) {
          entry.controller.abort();
          if (entry.url) URL.revokeObjectURL(entry.url);
          if (entries.get(key) === entry) entries.delete(key);
        }
      },
    };
  }

  onScopeDispose(() => {
    disposed = true;
    for (const entry of entries.values()) {
      entry.controller.abort();
      if (entry.url) URL.revokeObjectURL(entry.url);
    }
    entries.clear();
  });
  return { acquire };
}
