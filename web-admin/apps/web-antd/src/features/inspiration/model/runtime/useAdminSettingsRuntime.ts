import { onBeforeUnmount, onMounted, ref } from 'vue';
import { message } from 'ant-design-vue';
import {
  getAdminRetention,
  listAdminDependencies,
  listAdminProfiles,
  saveAdminConfig,
  type AdminConfigSavePayload,
  type AdminDependency,
  type AdminProfile,
  type AdminRetention,
} from '../../api';

export type SettingsSection = 'profiles' | 'dependencies' | 'retention' | 'industries';

/** 分页签读取，外部健康探针不阻塞当前配置表单。 */
export function useAdminSettingsRuntime() {
  const profiles = ref<AdminProfile[]>([]);
  const dependencies = ref<AdminDependency[]>([]);
  const retention = ref<AdminRetention[]>([]);
  const activeTab = ref<SettingsSection>('profiles');
  const loading = ref(false);
  const error = ref('');
  const saving = ref(false);
  const saveError = ref('');
  const editing = ref<AdminProfile | null>(null);
  const editorOpen = ref(false);
  let sequence = 0;

  async function load() {
    const request = ++sequence;
    const section = activeTab.value;
    if (section === 'industries') {
      loading.value = false;
      error.value = '';
      return;
    }
    loading.value = true;
    error.value = '';
    try {
      if (section === 'profiles') {
        const result = await listAdminProfiles();
        if (request === sequence) profiles.value = result;
      } else if (section === 'dependencies') {
        const result = await listAdminDependencies();
        if (request === sequence) dependencies.value = result;
      } else if (section === 'retention') {
        const result = await getAdminRetention();
        if (request === sequence) retention.value = result;
      }
    } catch (reason) {
      if (request === sequence)
        error.value =
          reason instanceof Error ? reason.message : '系统配置加载失败';
    } finally {
      if (request === sequence) loading.value = false;
    }
  }

  function edit(profile: AdminProfile) {
    if (saving.value || !profile.fields.length) return;
    editing.value = profile;
    saveError.value = '';
    editorOpen.value = true;
  }

  async function save(payload: AdminConfigSavePayload) {
    if (saving.value) return;
    saving.value = true;
    saveError.value = '';
    try {
      const result = await saveAdminConfig(payload);
      // 旧的列表请求不能覆盖刚刚保存的响应。
      sequence++;
      loading.value = false;
      profiles.value = profiles.value.map((item) =>
        item.configType === result.configType ? result : item,
      );
      editorOpen.value = false;
      message.success('当前配置已保存');
    } catch (reason) {
      saveError.value =
        reason instanceof Error ? reason.message : '配置保存失败';
    } finally {
      saving.value = false;
    }
  }

  onMounted(load);
  onBeforeUnmount(() => sequence++);
  return {
    activeTab,
    profiles,
    dependencies,
    retention,
    loading,
    error,
    load,
    saving,
    saveError,
    editing,
    editorOpen,
    edit,
    save,
  };
}
