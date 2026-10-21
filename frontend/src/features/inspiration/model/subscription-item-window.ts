/** Keep only the active feed window in reactive memory; evicted pages live in a
 * temporary IndexedDB database until the query/workspace is reset. Cursor-only
 * APIs cannot reload a previous page, so retaining that page is necessary. */
export const SUBSCRIPTION_WINDOW_LIMIT = 300;

export interface PageStorage<T> {
  get(key: string): Promise<T[]>;
  put(key: string, items: T[]): Promise<void>;
  remove(key: string): Promise<void>;
  dispose(): void;
}

let oldWindowsPruned = false;
function temporaryPageStorage<T>(): PageStorage<T> {
  let name = "";
  let pending: Promise<IDBDatabase> | undefined;
  let disposed = false;
  function database() {
    if (disposed) return Promise.reject(new Error("订阅窗口已关闭"));
    if (!oldWindowsPruned && typeof indexedDB.databases === "function") {
      oldWindowsPruned = true;
      // Browser crashes skip pagehide; remove only our expired temporary databases.
      void indexedDB.databases().then((databases) => {
        for (const entry of databases) {
          const timestamp = /^pip-subscription-window-(\d+)-/.exec(entry.name || "")?.[1];
          if (entry.name && timestamp && Date.now() - Number(timestamp) > 86_400_000) indexedDB.deleteDatabase(entry.name);
        }
      }).catch(() => {});
    }
    pending ||= new Promise<IDBDatabase>((resolve, reject) => {
      // Temporary names also work on HTTP deployments where randomUUID is absent.
      name = `pip-subscription-window-${Date.now()}-${crypto.getRandomValues(new Uint32Array(4)).join("-")}`;
      window.addEventListener("pagehide", onPageHide);
      const request = indexedDB.open(name, 1);
      request.onupgradeneeded = () => request.result.createObjectStore("pages");
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error);
    });
    return pending;
  }
  async function operation<R>(action: (store: IDBObjectStore) => IDBRequest<R>): Promise<R> {
    const db = await database();
    if (disposed) throw new Error("订阅窗口已关闭");
    return new Promise((resolve, reject) => {
      const transaction = db.transaction("pages", "readwrite");
      const request = action(transaction.objectStore("pages"));
      transaction.oncomplete = () => resolve(request.result);
      transaction.onabort = () => reject(transaction.error || new Error("订阅历史缓存写入失败"));
      transaction.onerror = () => reject(transaction.error);
    });
  }
  const storage: PageStorage<T> = {
    async get(key) {
      const value: unknown = await operation((store) => store.get(key));
      if (typeof value !== "string") throw new Error("订阅历史缓存已失效，请刷新列表");
      return JSON.parse(value) as T[];
    },
    async put(key, items) { await operation((store) => store.put(JSON.stringify(items), key)); },
    async remove(key) { await operation((store) => store.delete(key)); },
    dispose() {
      disposed = true;
      window.removeEventListener("pagehide", onPageHide);
      if (pending) void pending.then((db) => { db.close(); indexedDB.deleteDatabase(name); }).catch(() => {});
    },
  };
  function onPageHide(event: PageTransitionEvent) { if (!event.persisted) storage.dispose(); }
  return storage;
}

export class SubscriptionItemWindow<T> {
  private behind = 0;
  private ahead = 0;
  private disposed = false;
  private pending: Promise<unknown> | undefined;
  backendHasMore = false;
  constructor(private readonly storage: PageStorage<T> = temporaryPageStorage<T>()) {}
  get hasPrevious() { return this.behind > 0; }
  get hasNext() { return this.ahead > 0; }
  dispose() { this.disposed = true; this.storage.dispose(); }
  private ensureActive() { if (this.disposed) throw new Error("订阅窗口已关闭"); }

  /** Serialize both disk operations and the caller's reactive state read/write. */
  run<R>(operation: () => Promise<R>): Promise<R> {
    const execute = () => { this.ensureActive(); return operation(); };
    const result = this.pending ? this.pending.then(execute) : execute();
    const settled = result.catch(() => {});
    this.pending = settled;
    void settled.then(() => { if (this.pending === settled) this.pending = undefined; });
    return result;
  }
  /** Keep explicit read-state changes when a historical page returns to memory. */
  async updateArchived(update: (item: T) => T) {
    for (const [prefix, count] of [["back", this.behind], ["next", this.ahead]] as const) {
      for (let index = 0; index < count; index++) {
        this.ensureActive();
        const key = `${prefix}:${index}`;
        const items = await this.storage.get(key);
        const updated = items.map(update);
        if (updated.some((item, i) => item !== items[i])) await this.storage.put(key, updated);
      }
    }
  }

  async append(items: T[]): Promise<T[]> {
    this.ensureActive();
    const count = items.length - SUBSCRIPTION_WINDOW_LIMIT;
    if (count <= 0) return items;
    await this.storage.put(`back:${this.behind}`, items.slice(0, count));
    this.ensureActive();
    this.behind++;
    return items.slice(count);
  }

  async prepend(items: T[]): Promise<T[]> {
    this.ensureActive();
    if (items.length <= SUBSCRIPTION_WINDOW_LIMIT) return items;
    await this.storage.put(`next:${this.ahead}`, items.slice(SUBSCRIPTION_WINDOW_LIMIT));
    this.ensureActive();
    this.ahead++;
    return items.slice(0, SUBSCRIPTION_WINDOW_LIMIT);
  }

  async previous(items: T[]): Promise<T[]> {
    if (!this.hasPrevious) return items;
    const key = `back:${this.behind - 1}`;
    const page = await this.storage.get(key);
    const result = await this.prepend([...page, ...items]);
    this.ensureActive();
    this.behind--;
    await this.storage.remove(key).catch(() => {});
    return result;
  }

  async next(items: T[]): Promise<T[]> {
    if (!this.hasNext) return items;
    const key = `next:${this.ahead - 1}`;
    const page = await this.storage.get(key);
    const result = await this.append([...items, ...page]);
    this.ensureActive();
    this.ahead--;
    await this.storage.remove(key).catch(() => {});
    return result;
  }
}
