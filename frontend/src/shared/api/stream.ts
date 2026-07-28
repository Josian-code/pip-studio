import type { QueryParams } from "@/shared/lib/query";
import { buildApiUrl } from "./url";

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
  if (typeof window === "undefined" || !window.EventSource) {
    return { close: () => {}, source: null };
  }

  const query = {
    ...(options.query || {}),
    lastEventSeq: options.lastEventSeq || undefined,
  };
  const source = new EventSource(buildApiUrl(path, query));

  options.handlers?.forEach((handler) => {
    source.addEventListener(handler.event, (event) => {
      handler.onMessage(parseSseJsonPayload(event.data), event);
    });
  });

  return {
    close: () => source.close(),
    source,
  };
}
