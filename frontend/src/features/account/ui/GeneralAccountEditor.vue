<script setup lang="ts">
import { computed, inject, nextTick, ref, unref, type MaybeRef } from "vue";
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRouter } from "vue-router";
import { useEventListener } from "@vueuse/core";
import { AppAlert, AppAutoComplete, AppButton, AppForm, AppFormItem, AppInput, AppModal, AppSelect, AppTextarea } from "@/shared/ui";
import { creationLaunchPath } from "@/features/content/creation";
import { appMessage } from "@/shared/lib/notification";
import { ACCOUNT_PROFILE_OPTIONS, ACCOUNT_PROFILE_LANGUAGE_OPTIONS } from "../config/account-profile-options";
import { composeNotesWithTailConfig, parseTailConfigFromNotes } from "../lib/accountTail";
import { useAccountCreation } from "../model/runtime/useAccountCreation";
import { accountConnectionGuide, accountConnectionHelpUrl, accountConnectionMethodLabel } from "../lib/account-connection-guide";
import AccountConnectionFields from "./AccountConnectionFields.vue";
import AccountFieldLabel from "./AccountFieldLabel.vue";
import { useGeneralAccountEditor } from "../model/runtime/useGeneralAccountEditor";
import { useAccountEditorNavigation } from "../model/runtime/useAccountEditorNavigation";
import { useAccountProfileDomains } from "../model/runtime/useAccountProfileDomains";
import AccountTopicKeywordsEditor from "./AccountTopicKeywordsEditor.vue";
import AccountScenePreferencePanel from "./AccountScenePreferencePanel.vue";
import AccountExpressionDefaultsEditor from "./AccountExpressionDefaultsEditor.vue";
import AccountContentDefaultsEditor from "./AccountContentDefaultsEditor.vue";
import AccountConnectionParametersEditor from "./AccountConnectionParametersEditor.vue";
import AccountBasicRecordEditor from "./AccountBasicRecordEditor.vue";
import type { AccountProfileSnapshot, AccountScenePreference, SettingsOption } from "../api";
import type { AccountConfigTab } from "../types";

const props = defineProps<{
  workspaceId: string | number | null;
  platformKey: string;
  platformName: string;
  accountId: string | number | null;
  themeOptions: SettingsOption[];
  configTab: AccountConfigTab;
}>();
const emit = defineEmits<{ saved: [id: string]; cancel: []; "connection-changed": [] }>();
const router = useRouter();
const shellSession = inject<MaybeRef<{ permissions?: string[]; activeWorkspaceId?: string | number } | null> | null>("shellSession", null);
const permissions = computed(() => unref(shellSession)?.permissions ?? []);
const canManage = computed(() => permissions.value.includes("account.manage"));
const canCreate = computed(() => permissions.value.includes("content.write") && permissions.value.includes("content.read"));
const canReadPublish = computed(() => permissions.value.includes("publish.read"));
const target = computed(() => props.workspaceId && props.platformKey
  ? { workspaceId: String(props.workspaceId), platformKey: props.platformKey,
      ...(props.accountId ? { accountId: String(props.accountId) } : {}) }
  : null);
function finishCreation(id: string) { emit("saved", id); }
const runtime = useGeneralAccountEditor(() => target.value, finishCreation);
const {
  identity, snapshot, form, profile, topicsText, contentDefaults, mediaPreferences, avoidTermsText, mustPreserveText,
  avatarPreviewUrl, setAvatarFile,
  loading, saving, error, adoptSceneDefaults, reloadIdentity, reload,
  dirty, hasDirty, notices, conflict, resolveConflict, discard, saveAll,
} = runtime;
const newTarget = computed(() => props.accountId ? null : target.value);
const creation = useAccountCreation({ target: () => newTarget.value, editor: runtime, disabled: () => !canManage.value });
const newMethodOptions = computed(() => creation.setup.value?.methods.map((method) => ({ value: method.key, label: accountConnectionMethodLabel(method) })) ?? []);
const newGuide = computed(() => creation.method.value ? accountConnectionGuide(creation.method.value) : null);
const newConnectionHelp = computed(() => [
  "用于连接你在目标平台的账号，供后续发送作品使用。可全部留空稍后连接；填写时请补齐带星号的参数，密钥加密保存。",
  ...(newGuide.value?.steps ?? []),
].join("\n"));
const newHelpUrl = computed(() => accountConnectionHelpUrl(newGuide.value?.helpUrl));
const formSnapshot = computed<AccountProfileSnapshot | null>(() => snapshot.value ?? (creation.setup.value ? {
  workspaceId: String(props.workspaceId), accountId: "", identityVersion: 0, profileVersion: 0, schemaVersion: 3, source: null,
  profile, platformDeclaredContentTypes: creation.setup.value.platformDeclaredContentTypes,
  platformContentDefaults: creation.setup.value.platformContentDefaults,
} : null));
const profileOptions = Object.fromEntries(Object.entries(ACCOUNT_PROFILE_OPTIONS).map(([key, values]) =>
  [key, values.map((value) => ({ label: value, value }))]));
const languageOptions = computed(() => profile.languageTag && !ACCOUNT_PROFILE_LANGUAGE_OPTIONS.some((item) => item.value === profile.languageTag)
  ? [...ACCOUNT_PROFILE_LANGUAGE_OPTIONS, { value: profile.languageTag, label: profile.languageTag }] : ACCOUNT_PROFILE_LANGUAGE_OPTIONS);
const bodyNotes = computed({
  get: () => parseTailConfigFromNotes(profile.constraints.notes).cleanedNotes,
  set: (value: string) => { profile.constraints.notes = composeNotesWithTailConfig(value, parseTailConfigFromNotes(profile.constraints.notes).config); },
});
const profileDomains = useAccountProfileDomains();
const submitting = ref(false);
const connectionDirty = ref(false);
const parametersEditor = ref<InstanceType<typeof AccountConnectionParametersEditor> | null>(null);
const connectionRevision = ref(0);
const parametersBusy = ref(false);
const preferencesBusy = ref(false);
const preferencesDirty = ref(false);
const preferenceEditor = ref<InstanceType<typeof AccountScenePreferencePanel> | null>(null);
const pendingSceneAdoption = ref<AccountScenePreference | null>(null);
const busy = computed(() => submitting.value || saving.value || parametersBusy.value || preferencesBusy.value || creation.saving.value);
const controlsDisabled = computed(() => loading.value || busy.value || creation.loading.value || !canManage.value);
const anyDirty = computed(() => hasDirty.value || connectionDirty.value || preferencesDirty.value || creation.dirty.value);
const { leaveOpen, allowLeave, answerLeave, discardAndLeave } = useAccountEditorNavigation({
  dirty: () => anyDirty.value, busy: () => busy.value,
  discard: discardDrafts,
  onBusy: () => appMessage.info("当前保存或连接操作尚未返回，请稍候"),
});
const homepage = computed(() => {
  try {
    const value = new URL(identity.value?.accountUrl ?? "");
    return ["http:", "https:"].includes(value.protocol) && !value.username && !value.password ? value.href : "";
  } catch { return ""; }
});

function connectionChanged() {
  connectionRevision.value++;
  void reloadIdentity();
  emit("connection-changed");
}
function discardDrafts() {
  discard("record"); discard("profile"); discard("defaults");
  parametersEditor.value?.discard();
  preferenceEditor.value?.discard();
  creation.discard();
}
async function savePendingChanges() {
  if (controlsDisabled.value) return false;
  const saveTarget = target.value;
  const savePreferences = preferencesDirty.value;
  submitting.value = true;
  try {
    if (!props.accountId) {
      if (!await creation.save() || target.value !== saveTarget) return false;
      await nextTick();
      if (savePreferences && !await preferenceEditor.value?.save()) return false;
      if (target.value !== saveTarget || !identity.value) return false;
      return true;
    }
    if (!await saveAll() || target.value !== saveTarget) return false;
    await nextTick();
    if (savePreferences && !await preferenceEditor.value?.save()) return false;
    // 等待上一段保存解除子表单的禁用状态，再提交连接草稿。
    await nextTick();
    if (target.value !== saveTarget) return false;
    if (connectionDirty.value && !await parametersEditor.value?.save()) return false;
    if (target.value !== saveTarget) return false;
    appMessage.success("账号配置已保存");
    emit("connection-changed");
    return true;
  } finally {
    submitting.value = false;
  }
}
async function saveAccount() {
  if (await savePendingChanges() && !props.accountId && identity.value) finishCreation(identity.value.id);
}
async function reloadSafely() { if (await allowLeave()) reload(); }
async function startCreation() {
  if (!props.workspaceId || !props.accountId || !canCreate.value) return;
  await router.push(creationLaunchPath(String(props.workspaceId), { mode: "social", accountId: String(props.accountId) }));
}
function differenceValue(value: unknown) { return value == null || value === "" ? "未设置" : typeof value === "object" ? JSON.stringify(value) : String(value); }
onBeforeRouteLeave(allowLeave);
onBeforeRouteUpdate((to, from) => {
  const keys = ["accountId", "mode", "platformKey", "workspaceId"];
  if (to.query["section"] === from.query["section"] && keys.every((key) => to.query[key] === from.query[key])) return true;
  return allowLeave();
});
useEventListener(window, "beforeunload", (event: BeforeUnloadEvent) => {
  if (!anyDirty.value && !busy.value) return;
  event.preventDefault(); event.returnValue = "";
});
</script>

<template>
  <div class="w-full min-w-0 bg-white text-studio-text">
    <header class="flex flex-wrap items-start justify-between gap-4 border-b border-studio-line pb-5">
      <div>
        <span v-if="accountId" class="text-[14px] font-medium text-studio-primary">{{ platformName }}</span>
        <div class="mt-1 flex items-center gap-3">
          <h2 class="text-[24px] font-semibold leading-8">{{ accountId ? identity?.name || "账号配置" : `新增${platformKey === 'wechat_mp' ? '公众号' : platformName}账号` }}</h2>
        </div>

        <a v-if="homepage" :href="homepage" target="_blank" rel="noopener noreferrer" class="mt-2 inline-block text-[14px] text-studio-primary">公开主页</a>
      </div>
      <div class="flex flex-wrap gap-2">
        <AppButton v-if="accountId && canCreate" :disabled="busy || loading || !identity" @click="startCreation">开始创作</AppButton>
        <RouterLink v-if="accountId && canReadPublish" :to="{ path: '/publish', query: { section: 'records' } }" class="inline-flex items-center px-3 text-[14px] text-studio-primary">发布中心记录</RouterLink>
        <AppButton :disabled="busy" @click="emit('cancel')">返回账号</AppButton>
      </div>
    </header>

    <AppAlert v-if="!canManage" type="info" show-icon message="你可以查看账号；维护资料、画像和连接需要账号管理权限。" class="mt-5" />
    <AppAlert v-if="error && !Object.values(notices).some((notice) => notice.error === error)" type="warning" show-icon :message="error" class="my-4" />
    <AppButton v-if="error && accountId" class="mb-4" :disabled="loading || busy" @click="reloadSafely">重新读取账号</AppButton>

    <AppForm layout="vertical" :aria-busy="loading || busy">
      <fieldset :disabled="submitting" class="w-full min-w-0">
      <template v-if="!accountId">
        <AppAlert v-if="creation.message.value" type="warning" show-icon :message="creation.message.value" class="my-4" />
        <AppButton v-if="!creation.setup.value && !creation.loading.value" class="my-4" @click="creation.reload">重新读取平台配置</AppButton>
      </template>
        <section class="my-6 space-y-5" aria-label="基本信息">
          <h3 class="text-[18px] font-semibold leading-6"><AccountFieldLabel label="基本信息" help="给账号起一个容易识别的名称即可。头像选填，支持 PNG、JPEG、GIF，最大 2 MiB；选图后预览，保存账号时上传。" /></h3>
          <AccountBasicRecordEditor :value="form" :avatar-preview="avatarPreviewUrl" :disabled="controlsDisabled"
            @update:value="Object.assign(form, $event)" @avatar-file="setAvatarFile" @avatar-clear="setAvatarFile(null)" />
          <AppAlert v-if="notices.record.error" type="warning" show-icon :message="notices.record.error" />
        </section>
        <section v-if="!accountId" class="my-6 space-y-5 border-t border-studio-line pt-6" aria-label="平台连接">
          <div class="flex items-center justify-between gap-3">
            <h3 class="text-[18px] font-semibold leading-6"><AccountFieldLabel label="平台连接" :help="newConnectionHelp" /></h3>
            <a v-if="newHelpUrl" :href="newHelpUrl" target="_blank" rel="noopener noreferrer" class="text-[14px] text-studio-primary">参数获取指引 ↗</a>
          </div>
          <AppFormItem v-if="newMethodOptions.length > 1" label="连接方式" class="max-w-sm">
            <AppSelect :value="creation.methodKey.value" :options="newMethodOptions" :disabled="controlsDisabled || Boolean(creation.pending.value)" @update:value="creation.selectMethod" />
          </AppFormItem>
          <AccountConnectionFields v-if="creation.method.value" :fields="creation.pending.value?.fields ?? creation.method.value.fields"
            :values="creation.pending.value?.values ?? creation.values.value" v-model:secrets="creation.secrets.value"
            :disabled="controlsDisabled" :ordinary-readonly="Boolean(creation.pending.value)" @update:values="creation.values.value = $event" />
          <p v-if="creation.method.value && !creation.method.value.connectionSupported && creation.method.value.type !== 'none'" class="text-[14px] text-studio-secondary">在线授权暂未开放，可先保存账号资料和画像。</p>
          <p v-else-if="creation.setup.value && !creation.method.value?.fields.length" class="text-[14px] text-studio-secondary">当前无需填写连接参数。</p>
        </section>
      <section v-if="accountId" class="my-6 space-y-5 border-t border-studio-line pt-6" aria-label="平台连接">
        <AccountConnectionParametersEditor ref="parametersEditor" :workspace-id="workspaceId" :account-id="accountId" :revision="connectionRevision"
          :disabled="saving || loading || preferencesBusy || !canManage" @changed="connectionChanged" @busy-change="parametersBusy = $event" @dirty-change="connectionDirty = $event" />
      </section>

      <section class="my-6 space-y-6 border-t border-studio-line pt-6" aria-label="账号画像">
        <div>
          <h3 class="text-[18px] font-semibold leading-6"><AccountFieldLabel label="账号画像" help="维护账号长期写什么、写给谁看，以及使用的语言和视角；创作时自动沿用。" /></h3>
        </div>
        <AppAlert v-if="notices.profile.error" type="warning" show-icon :message="notices.profile.error" />
        <template v-if="!accountId || snapshot">
          <div class="grid grid-cols-1 items-start gap-x-6 gap-y-5 md:grid-cols-2">
            <AppFormItem label="内容领域">
              <AppAutoComplete v-model:value="profile.domain" :options="profileDomains.options.value" :maxlength="128" :disabled="controlsDisabled" aria-label="内容领域" placeholder="选择大类，如教育、美食、科技，也可自定义" />
              <div v-if="profileDomains.error.value" class="mt-2 text-[12px] text-studio-secondary" role="status">领域选项读取失败，可直接输入。<AppButton type="text" size="small" :disabled="profileDomains.loading.value" @click="profileDomains.reload">重试</AppButton></div>
            </AppFormItem>
            <AppFormItem label="常写主题">
              <AccountTopicKeywordsEditor :key="String(accountId)" v-model:value="topicsText" :disabled="controlsDisabled" />
            </AppFormItem>
            <AppFormItem label="目标读者">
              <AppAutoComplete v-model:value="profile.audience" :options="profileOptions['audience']" :maxlength="4000" :disabled="controlsDisabled" aria-label="目标读者" placeholder="例如：零基础学习者、职场新人" />
            </AppFormItem>
            <AppFormItem label="表达语气"><AppAutoComplete v-model:value="profile.constraints.tone" :options="profileOptions['tone']" :maxlength="1000" :disabled="controlsDisabled" aria-label="表达语气" placeholder="选择或自定义" /></AppFormItem>
            <AppFormItem label="账号定位">
              <AppTextarea v-model:value="profile.positioning" :rows="2" :maxlength="4000" :disabled="controlsDisabled" aria-label="账号定位" placeholder="例如：为职场新人分享实用办公技巧" />
            </AppFormItem>
            <AppFormItem label="输出语言"><AppSelect v-model:value="profile.languageTag" :options="languageOptions" :disabled="controlsDisabled" aria-label="输出语言" /></AppFormItem>
            <AppFormItem label="叙述视角"><AppAutoComplete v-model:value="profile.writingPersona" :options="profileOptions['writingPersona']" :maxlength="128" :disabled="controlsDisabled" aria-label="叙述视角" placeholder="例如：同行分享、编辑观察" /></AppFormItem>
            <AppFormItem label="固定称呼和用词（选填）" class="md:col-span-2"><AppTextarea v-model:value="bodyNotes" :disabled="controlsDisabled" :rows="2" :maxlength="8000" aria-label="固定称呼和用词" placeholder="例如：称读者为“同学”，把“客户”写成“用户”。没有固定用法可留空。" /></AppFormItem>
            <AppFormItem label="必须包含"><AppTextarea v-model:value="mustPreserveText" :disabled="controlsDisabled" :rows="2" :maxlength="8000" aria-label="必须包含" placeholder="每行一条，只填每篇都要保留的信息。单篇事实在创作时填写。" /></AppFormItem>
            <AppFormItem label="不要出现"><AppTextarea v-model:value="avoidTermsText" :disabled="controlsDisabled" :rows="2" :maxlength="8000" aria-label="不要出现" placeholder="每行一条，例如：全网第一" /></AppFormItem>
          </div>
        </template>
        <p v-else class="rounded-lg border border-dashed border-studio-line p-5 text-[14px] leading-5 text-studio-secondary">{{ loading ? "正在读取内容画像" : "先保存账号资料，即可配置长期画像。平台未连接也可以保存画像。" }}</p>
      </section>

      <section class="my-6 space-y-5 border-t border-studio-line pt-6" aria-label="创作默认">
        <div>
          <h3 class="text-[18px] font-semibold leading-6"><AccountFieldLabel label="创作默认" help="用于预填后续创作的字数、画布、数量和时长。未自定义的项目使用平台或系统默认值，本次创作时仍可调整。" /></h3>
        </div>
        <AppAlert v-if="notices.defaults.error" type="warning" show-icon :message="notices.defaults.error" />
        <AccountContentDefaultsEditor v-if="formSnapshot" v-model:value="contentDefaults" :snapshot="formSnapshot" :platform-key="platformKey" :initial-content-type="configTab === 'sticker' ? 'image' : 'article'" :disabled="controlsDisabled">
          <template #presentation="{ contentType }">
            <AccountScenePreferencePanel v-if="platformKey === 'wechat_mp'" ref="preferenceEditor"
              :key="`${workspaceId}:${platformKey}:${accountId || 'new'}`" :creating="!accountId" :content-type="contentType"
              :legacy-specs="Boolean(snapshot && snapshot.schemaVersion < 3)"
              :workspace-id="workspaceId" :account-id="accountId || identity?.id || null" :theme-options="themeOptions"
              :revision="snapshot?.profileVersion ?? 0" :disabled="controlsDisabled" @adopt="pendingSceneAdoption = $event"
              @busy-change="preferencesBusy = $event" @dirty-change="preferencesDirty = $event" />
          </template>
          <template #default="{ contentType }">
            <AccountExpressionDefaultsEditor :profile="profile" @update:profile="Object.assign(profile, $event)" v-model:media="mediaPreferences"
              :platform-key="platformKey" :content-type="contentType" :disabled="controlsDisabled" />
            <section v-if="platformKey === 'wechat_mp' && contentType === 'article'" class="space-y-4" aria-label="公众号发布资料">
              <h4 class="text-[16px] font-semibold leading-6">发布资料</h4>
              <AppFormItem class="max-w-sm" label="默认署名">
                <AppInput v-model:value="form.authorName" :disabled="controlsDisabled" :maxlength="128"
                  aria-label="默认署名" placeholder="选填，准备微信草稿时可按平台规则修改" />
              </AppFormItem>
            </section>
          </template>
        </AccountContentDefaultsEditor>
        <p v-else class="text-[14px] leading-5 text-studio-secondary">{{ creation.loading.value ? '正在读取平台默认值' : '平台配置读取后显示默认值' }}</p>
      </section>


      </fieldset>
      <div class="flex items-center justify-end gap-3 border-t border-studio-line pb-12 pt-4">
        <AppButton :disabled="busy" @click="emit('cancel')">取消</AppButton>
        <AppButton v-if="canManage" type="primary" :loading="busy"
          :disabled="controlsDisabled || !form.name.trim() || (accountId ? !identity || !snapshot || !anyDirty : !creation.setup.value || runtime.creationUncertain.value)"
          @click="saveAccount">保存账号</AppButton>
      </div>
    </AppForm>
    <AppModal :open="leaveOpen" title="确认放弃修改？" size="md" description="确认后将放弃本次未保存的修改并离开，已保存的内容不受影响。"
      :closable="!busy" :mask-closable="!busy" @update:open="!$event && answerLeave(false)">
      <p class="text-[14px] leading-5 text-studio-secondary">{{ [dirty.record ? '账号资料' : '', dirty.profile ? '内容画像' : '', dirty.defaults || preferencesDirty ? '创作默认' : '', connectionDirty ? '连接配置' : ''].filter(Boolean).join('、') }}</p>
      <template #footer>
        <AppButton :disabled="busy" @click="answerLeave(false)">返回</AppButton>
        <AppButton type="primary" :disabled="busy" @click="discardAndLeave">确认</AppButton>
      </template>
    </AppModal>
    <AppModal :open="Boolean(pendingSceneAdoption)" title="采用历史图片规格" size="md" description="先核对两边的图片规格。采用只更新默认值草稿，保存创作默认后才迁移旧尺寸和数量；已有作品、连接及排版偏好保留。"
      @update:open="!$event && (pendingSceneAdoption = null)">
      <p class="text-[14px] leading-5">当前账号覆盖：{{ differenceValue(contentDefaults.image ?? {}) }}</p>
      <p class="mt-3 text-[14px] leading-5">历史配置：{{ pendingSceneAdoption?.stickerDefaultRatio.replace(':', ' × ') }} 像素，{{ pendingSceneAdoption?.stickerDefaultImageCount }} 张</p>
      <template #footer>
        <AppButton @click="pendingSceneAdoption = null">保留当前</AppButton>
        <AppButton type="primary" :disabled="controlsDisabled" @click="pendingSceneAdoption && adoptSceneDefaults(pendingSceneAdoption); pendingSceneAdoption = null">采用到默认值草稿</AppButton>
      </template>
    </AppModal>
    <AppModal :open="Boolean(conflict)" title="核对账号最新版本" size="lg" description="最新值与本次修改如下。采用最新版本会保留你实际修改的字段，其他字段使用最新值；随后仍需点击保存账号。"
      @update:open="!$event && (conflict = null)">
      <div class="max-h-80 space-y-4 overflow-y-auto text-[14px] leading-5">
        <div v-for="difference in conflict?.differences" :key="difference.path" class="rounded-lg border border-studio-line p-3">
          <p class="font-medium">{{ difference.path }}{{ difference.localChanged ? ' · 本次修改' : ' · 远端已修改' }}</p>
          <p class="mt-1 whitespace-pre-wrap break-all text-studio-secondary">最新：{{ differenceValue(difference.latest) }}</p>
          <p class="mt-1 whitespace-pre-wrap break-all">草稿：{{ differenceValue(difference.draft) }}</p>
        </div>
      </div>
      <template #footer>
        <AppButton @click="conflict = null">保留草稿继续编辑</AppButton>
        <AppButton type="primary" :disabled="saving" @click="resolveConflict">采用最新版本并保留本次修改</AppButton>
      </template>
    </AppModal>
  </div>
</template>
