import { effectScope, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useAccountEditorNavigation } from "./useAccountEditorNavigation";

describe("account unsaved changes navigation", () => {
  let scope: ReturnType<typeof effectScope>, navigation: ReturnType<typeof useAccountEditorNavigation>;
  const dirty = ref(true), busy = ref(false);
  const discard = vi.fn(), onBusy = vi.fn();
  beforeEach(() => {
    vi.clearAllMocks(); dirty.value = true; busy.value = false;
    scope = effectScope();
    navigation = scope.run(() => useAccountEditorNavigation({ dirty: () => dirty.value, busy: () => busy.value, discard, onBusy }))!;
  });
  afterEach(() => scope.stop());
  it("leaves directly when nothing has changed", async () => {
    dirty.value = false;
    expect(await navigation.allowLeave()).toBe(true);
    expect(navigation.leaveOpen.value).toBe(false);
    expect(discard).not.toHaveBeenCalled();
  });
  it("discards only after an explicit choice and continuing edits cancels navigation", async () => {
    const canceled = navigation.allowLeave();
    navigation.answerLeave(false);
    expect(await canceled).toBe(false);
    expect(discard).not.toHaveBeenCalled();
    const leaving = navigation.allowLeave();
    navigation.discardAndLeave();
    expect(await leaving).toBe(true);
    expect(discard).toHaveBeenCalledOnce();
  });
  it("blocks leaving while an operation is still returning and releases a pending guard on teardown", async () => {
    busy.value = true;
    expect(await navigation.allowLeave()).toBe(false);
    expect(onBusy).toHaveBeenCalledOnce();
    expect(navigation.leaveOpen.value).toBe(false);
    busy.value = false;
    const leaving = navigation.allowLeave();
    scope.stop();
    expect(await leaving).toBe(false);
  });
});
