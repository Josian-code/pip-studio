import { computed, onScopeDispose, ref, watch } from "vue";
import { getPlatformAccountSetup } from "../../api";
import type { PlatformAccountSetup } from "../../api";
import type { useGeneralAccountEditor } from "./useGeneralAccountEditor";
import { useAccountConnectionParameters } from "./useAccountConnectionParameters";

/** 单页新增复用资料、画像与受控连接保存；部分成功后留在原账号继续，秘密只留在内存。 */
export function useAccountCreation(options: {
  target: () => { workspaceId: string; platformKey: string } | null;
  editor: ReturnType<typeof useGeneralAccountEditor>;
  disabled: () => boolean;
}) {
  const setup = ref<PlatformAccountSetup | null>(null);
  const loading = ref(false);
  const saving = ref(false);
  const error = ref("");
  const methodKey = ref("");
  const values = ref<Record<string, string>>({});
  const secrets = ref<Record<string, string>>({});
  const retry = ref(0);
  let generation = 0;
  let disposed = false;
  const method = computed(() => setup.value?.methods.find((item) => item.key === methodKey.value));
  const hasParameters = computed(() => Object.values(values.value).some((value) => value.trim()) || Object.values(secrets.value).some(Boolean));
  const connectionTarget = computed(() => {
    const target = options.target();
    const accountId = options.editor.identity.value?.id;
    return target && accountId ? { workspaceId: target.workspaceId, accountId } : null;
  });
  const connection = useAccountConnectionParameters({
    target: () => connectionTarget.value, disabled: options.disabled, onChanged: () => {},
  });
  const pending = computed(() => connection.pending.value);
  const dirty = computed(() => hasParameters.value || connection.requiresAttention.value);
  const message = computed(() => error.value || connection.actionError.value || connection.error.value);

  watch([options.target, retry], async ([target], _, cleanup) => {
    const active = ++generation;
    const controller = new AbortController();
    cleanup(() => { generation++; controller.abort(); });
    setup.value = null; methodKey.value = ""; values.value = {}; secrets.value = {}; error.value = ""; saving.value = false;
    loading.value = Boolean(target);
    if (!target) return;
    try {
      const result = await getPlatformAccountSetup(target, controller.signal);
      if (active !== generation) return;
      setup.value = result;
      methodKey.value = result.methods[0]?.key ?? "";
    } catch (cause) {
      if (active === generation) error.value = cause instanceof Error ? cause.message : "平台配置读取失败，请重试";
    } finally { if (active === generation) loading.value = false; }
  }, { immediate: true });

  function selectMethod(value: unknown) {
    if (saving.value || pending.value || connection.recovery.value) return;
    methodKey.value = String(value ?? ""); values.value = {}; secrets.value = {}; error.value = "";
  }
  function discard() { values.value = {}; secrets.value = {}; connection.discard(); }

  async function save() {
    if (saving.value || loading.value || !setup.value || options.disabled()) return false;
    error.value = "";
    const selected = method.value;
    const withConnection = hasParameters.value || Boolean(connection.recovery.value);
    if (withConnection && selected && !connection.recovery.value) {
      const invalid = selected.fields.find((field) => {
        const value = (field.secret ? secrets.value : values.value)[field.key] ?? "";
        return field.required && !value.trim() || value.length > field.maxLength
          || value && field.inputType === "select" && !field.options?.some((option) => option.value === value);
      });
      if (invalid) { error.value = `请正确填写${invalid.label}，或清空连接参数后稍后配置。`; return false; }
    }
    saving.value = true;
    const active = generation;
    try {
      if (!await options.editor.saveCreation() || active !== generation || disposed) return false;
      if (withConnection && selected) {
        await connection.reload();
        if (active !== generation || disposed || !connection.state.value || connection.error.value) return false;
        const latest = connection.state.value.methods.find((item) => item.key === selected.key);
        if (JSON.stringify(latest) !== JSON.stringify(selected)) {
          error.value = "平台连接要求已更新，请返回账号列表，在已创建账号中核对后配置。账号资料和画像已保存。";
          secrets.value = {};
          return false;
        }
        if (!connection.recovery.value) {
          connection.selectMethod(selected.key);
          connection.values.value = { ...values.value };
        }
        connection.secrets.value = { ...secrets.value };
        const saved = await connection.save();
        if (active !== generation || disposed) return false;
        secrets.value = {};
        if (!saved) {
          if (connection.actionError.value || connection.error.value) {
            error.value = `账号资料已保存，连接配置未完成：${connection.actionError.value || connection.error.value}`;
          } else if (connection.pending.value) {
            error.value = "已恢复待完成的连接配置，请核对参数、补填密钥后再次保存。";
          }
          return false;
        }
      }
      if (active !== generation || disposed || !options.editor.identity.value) return false;
      values.value = {}; secrets.value = {};
      return true;
    } finally { if (active === generation) saving.value = false; }
  }
  onScopeDispose(() => { disposed = true; generation++; secrets.value = {}; });
  return { setup, method, methodKey, values, secrets, pending, loading, saving, message, dirty,
    selectMethod, discard, save, reload: () => { retry.value++; } };
}
