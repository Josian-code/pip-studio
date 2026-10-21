import { onScopeDispose, ref } from "vue";

/** 账号页普通草稿离开保护；连接保存仍由原确认流程处理，不代替用户确认。 */
export function useAccountEditorNavigation(options: {
  dirty: () => boolean;
  busy: () => boolean;
  discard: () => void;
  onBusy: () => void;
}) {
  const leaveOpen = ref(false);
  let resolveLeave: ((value: boolean) => void) | null = null;
  function answerLeave(value: boolean) {
    leaveOpen.value = false;
    resolveLeave?.(value);
    resolveLeave = null;
  }
  async function allowLeave() {
    if (options.busy()) { options.onBusy(); return false; }
    if (!options.dirty()) return true;
    resolveLeave?.(false);
    leaveOpen.value = true;
    return new Promise<boolean>((resolve) => { resolveLeave = resolve; });
  }
  function discardAndLeave() {
    if (options.busy()) return;
    options.discard();
    answerLeave(true);
  }
  onScopeDispose(() => { resolveLeave?.(false); resolveLeave = null; });
  return { leaveOpen, allowLeave, answerLeave, discardAndLeave };
}
