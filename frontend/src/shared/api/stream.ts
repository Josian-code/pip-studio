import type { QueryParams } from "@/shared/lib/query";
import { apiGetEventStream } from "./request";

export interface SseEventHandler<T = unknown> {
  event: string;
  onMessage: (payload: T, event: MessageEvent<string>) => void;
}

export interface SseConnection {
  close: () => void;
  source: EventSource | null;
}

export interface SseOptions {
  handlers?: SseEventHandler[] | undefined;
  lastEventSeq?: number | string | null | undefined;
  /** 重连时从消费端读取已合并的最新游标，避免断线后回放旧快照。 */
  getLastEventSeq?: (() => number | string | undefined) | undefined;
  query?: QueryParams | undefined;
}

function parseSseJsonPayload(data: string): unknown {
  try {
    return JSON.parse(data);
  } catch {
    return { type: "raw", data };
  }
}

/**
 * 建立 SSE 连接，统一 query 拼接、lastEventSeq 追加和关闭句柄。
 */
export function createSseConnection(path: string, options: SseOptions = {}): SseConnection {
  const controller = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;

  // 任务接口要求登录请求头。Fetch 读取原有 SSE 帧，令牌只由统一请求层写入。
  async function connect() {
    if (controller.signal.aborted) return;
    try {
      const query = { ...options.query, lastEventSeq: options.getLastEventSeq?.() || options.lastEventSeq || undefined };
      const response = await apiGetEventStream(path, { query }, controller.signal);
      if (!response.body || !response.headers.get("content-type")?.includes("text/event-stream")) return;
      const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
      let buffer = "";
      try {
        while (!controller.signal.aborted) {
          const chunk = await reader.read();
          if (chunk.done) break;
          buffer += chunk.value;
          const frames = buffer.split(/\r?\n\r?\n/);
          buffer = frames.pop() ?? "";
          for (const frame of frames) {
            if (controller.signal.aborted) return;
            const lines = frame.split(/\r?\n/);
            const name = lines.find((line) => line.startsWith("event:"))?.slice(6).trim() || "message";
            const data = lines.filter((line) => line.startsWith("data:")).map((line) => line.slice(5).replace(/^ /,"")).join("\n");
            if (!data) continue;
            const event = new MessageEvent<string>(name, { data });
            for (const handler of options.handlers ?? []) {
              if (handler.event === name) handler.onMessage(parseSseJsonPayload(data), event);
            }
          }
        }
      } finally {
        reader.releaseLock();
      }
    } catch (error) {
      const status = (error as { status?: number })?.status;
      if (status && status >= 400 && status < 500) return;
    }
    if (!controller.signal.aborted) timer = setTimeout(connect, 3000);
  }

  if (typeof window !== "undefined") void connect();
  return {
    close: () => { clearTimeout(timer); controller.abort(); },
    source: null,
  };
}
