import { effectScope, nextTick } from "vue";
import { afterEach, expect, it, vi } from "vitest";
import { useAccountProfileDomains } from "./useAccountProfileDomains";

const read = vi.hoisted(() => vi.fn());
vi.mock("../../api", () => ({ getAccountContentDomains: read }));
let scope: ReturnType<typeof effectScope>;
afterEach(() => { scope.stop(); vi.resetAllMocks(); });

it("uses the current content dictionary, excludes disabled options and can retry a failed read", async () => {
  read.mockRejectedValueOnce(new Error("offline"));
  scope = effectScope();
  const runtime = scope.run(useAccountProfileDomains)!;
  await vi.waitFor(() => expect(runtime.error.value).toBe(true));
  expect(runtime.options.value).toEqual([]);
  read.mockResolvedValueOnce([
    { key: "education", label: "教育", enabled: true },
    { key: "new_domain", label: "新内容领域", enabled: true },
    { key: "disabled", label: "已停用", enabled: false },
  ]);
  runtime.reload();
  await vi.waitFor(() => expect(runtime.options.value).toEqual([
    { label: "教育", value: "教育" }, { label: "新内容领域", value: "新内容领域" },
  ]));
  expect(runtime.error.value).toBe(false);
});

it("cancels replaced or disposed requests and ignores late results", async () => {
  let finish!: (value: unknown) => void;
  read.mockImplementationOnce(() => new Promise((resolve) => { finish = resolve; }));
  scope = effectScope();
  const runtime = scope.run(useAccountProfileDomains)!;
  const firstSignal = read.mock.calls[0]![0] as AbortSignal;
  read.mockResolvedValueOnce([{ key: "tech", label: "科技", enabled: true }]);
  runtime.reload();
  await vi.waitFor(() => expect(runtime.options.value).toEqual([{ label: "科技", value: "科技" }]));
  expect(firstSignal.aborted).toBe(true);
  finish([{ key: "old", label: "过期列表", enabled: true }]);
  await nextTick();
  expect(runtime.options.value).toEqual([{ label: "科技", value: "科技" }]);
  scope.stop();
  expect((read.mock.calls[1]![0] as AbortSignal).aborted).toBe(true);
});
