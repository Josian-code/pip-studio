import { describe, expect, it, vi } from "vitest";
import { createSseConnection } from "./stream";
import { apiGetEventStream } from "./request";

vi.mock("./request", () => ({ apiGetEventStream: vi.fn() }));

describe("任务事件流", () => {
  it("处理跨分片的中文、换行和多个事件，关闭后终止订阅", async () => {
    const bytes = new TextEncoder().encode(
      'event:task\r\ndata:{"name":"导入完成"}\r\n\r\nevent:task\ndata:{"count":4}\n\n'
    );
    const stream = new ReadableStream({
      start(controller) {
        for (const byte of bytes) controller.enqueue(Uint8Array.of(byte));
        controller.close();
      },
    });
    vi.mocked(apiGetEventStream).mockResolvedValueOnce(
      new Response(stream, { headers: { "content-type": "text/event-stream" } })
    );
    const events: unknown[] = [];
    const connection = createSseConnection("/execution/job/events", {
      lastEventSeq: 7,
      query: { jobId: "8" },
      handlers: [{ event: "task", onMessage: (payload) => events.push(payload) }],
    });
    try {
      await vi.waitFor(() => expect(events).toEqual([{ name: "导入完成" }, { count: 4 }]));
    } finally {
      connection.close();
    }
    const request = vi.mocked(apiGetEventStream).mock.calls[0];
    expect(request?.[1].query).toEqual({ lastEventSeq: 7, jobId: "8" });
    expect(request?.[2].aborted).toBe(true);
  });
  it("断线只从已消费的最新事件序号恢复，关闭后不再请求", async () => {
    vi.useFakeTimers();
    const read = vi.mocked(apiGetEventStream);
    read.mockReset().mockRejectedValue(new Error("断线"));
    let cursor = 7;
    const connection = createSseConnection("/execution/job/events", {
      lastEventSeq: 7, getLastEventSeq: () => cursor, query: { jobId: "8", workspaceId: "42" },
    });
    try {
      await vi.advanceTimersByTimeAsync(0);
      cursor = 16;
      await vi.advanceTimersByTimeAsync(3000);
      expect(read.mock.calls[1]?.[1].query).toEqual({ workspaceId: "42", lastEventSeq: 16, jobId: "8" });
      connection.close();
      await vi.advanceTimersByTimeAsync(6000);
      expect(read).toHaveBeenCalledTimes(2);
    } finally {
      connection.close();
      vi.useRealTimers();
    }
  });
});
