<script setup lang="ts">
import { computed } from "vue";
import { HelpCircle } from "lucide-vue-next";

import {
  AppButton,
  AppForm,
  AppFormItem,
  AppInput,
  AppSelect,
  AppTextarea,
  AppTooltip,
} from "@/shared/ui";
import {
  ACCOUNT_AUDIENCE_OPTIONS as audienceOptions,
  ACCOUNT_AUDIENCE_PLACEHOLDER as audiencePlaceholder,
  ACCOUNT_NOTES_PLACEHOLDER as notesPlaceholder,
  ACCOUNT_STYLE_PROFILE_PLACEHOLDER as styleProfilePlaceholder,
  ACCOUNT_TOPICS_PLACEHOLDER as topicsPlaceholder,
} from "@/features/account/config";
import type { AccountConfigTab, AccountRecord } from "../types";
import AccountConnectionPanel from "./AccountConnectionPanel.vue";

type SelectOption = {
  colors?: Record<string, string> | undefined;
  description?: string | undefined;
  label?: string | undefined;
  name?: string | undefined;
  summary?: string | undefined;
  value?: unknown | undefined;
};

interface AccountForm extends AccountRecord {
  accountId?: string | number | null | undefined;
  name?: string | undefined;
  positioning?: string | undefined;
  domain?: string | undefined;
  languageTag?: string | undefined;
  visualStyle?: string | undefined;
  avoidTerms?: string | undefined;
  mustPreserve?: string | undefined;
  profileNotes?: string | undefined;
  wechatAuthor?: string | undefined;
  wechatAppId?: string | undefined;
  wechatSecret?: string | undefined;
  writingPersona?: string | undefined;
  defaultTheme?: string | undefined;
  audience?: string | undefined;
  tone?: string | undefined;
  topics?: string | undefined;
  styleProfile?: string | undefined;
  stickerDefaultImageCount?: number | undefined;
  stickerDefaultRatioPreset?: string | undefined;
  stickerDefaultWidth?: number | undefined;
  stickerDefaultHeight?: number | undefined;
  stickerDefaultCaptionWords?: number | undefined;
  stickerNotes?: string | undefined;
}

const domainOptions = ["科技", "教育", "职场", "商业", "生活方式", "美食", "旅行", "母婴", "健康"].map((value) => ({ label: value, value }));
const languageOptions = ["zh-CN", "zh-TW", "en-US", "ja-JP", "ko-KR"].map((value) => ({ label: value, value }));
const styleOptions = ["清晰专业", "轻松自然", "温暖陪伴", "理性克制", "故事化", "观点鲜明"].map((value) => ({ label: value, value }));
const visualOptions = ["明亮生活化", "简洁留白", "专业稳重", "温暖柔和", "高对比", "品牌统一"].map((value) => ({ label: value, value }));
const boundaryOptions = ["不涉及医疗、投资和法律确定性承诺", "不使用夸张、绝对化和贬损表达", "涉及事实时标明来源", "保留品牌名称和关键步骤"].map((value) => ({ label: value, value }));
const factOptions = ["默认核验关键事实", "引用外部资料时保留来源", "不需要额外核验", "按本次创作要求决定"].map((value) => ({ label: value, value }));
const fallbackPersonaOptions = ["行业观察者", "知识讲解者", "经验分享者", "品牌主理人", "生活记录者"].map((value) => ({ label: value, value }));
const fallbackToneOptions = ["清晰专业", "轻松自然", "温暖陪伴", "理性克制", "观点鲜明"].map((value) => ({ label: value, value }));

const accountConfigTab = defineModel<AccountConfigTab>("accountConfigTab", { default: "wechat" });

interface AccountConfigEditorProps {
  workspaceId?: string | number | null | undefined;
  platformName?: string | undefined;
  platformKey?: string | undefined;
  accountForm: AccountForm;
  accountFormMode?: string | undefined;
  saving?: boolean | undefined;
  loading?: boolean | undefined;
  themeOptions?: SelectOption[] | undefined;
  personaQuickOptions?: SelectOption[] | undefined;
  toneQuickOptions?: SelectOption[] | undefined;
}

const props = withDefaults(defineProps<AccountConfigEditorProps>(), {
  workspaceId: null,
  platformName: "平台账号",
  platformKey: "",
  accountFormMode: "edit",
  saving: false,
  loading: false,
  themeOptions: () => [],
  personaQuickOptions: () => [],
  toneQuickOptions: () => [],
});

const emit = defineEmits<{
  "connection-changed": [];
  cancel: [];
  save: [];
  "set-sticker-size-from-ratio": [value: unknown];
  "sync-sticker-custom-size": [];
  "update-account-field": [field: keyof AccountForm, value: unknown];
}>();

const accountSelectPopupClass = "account-config-select-dropdown";
const accountIdentityLabel = computed(() => props.platformKey === "wechat_mp" || props.platformKey === "wechat-official"
  ? "AppID" : "平台账号标识");
const profileCompletion = computed(() => {
  const fields = [
    props.accountForm.positioning,
    props.accountForm.domain,
    props.accountForm.topics,
    props.accountForm.audience,
    props.accountForm.writingPersona,
    props.accountForm.tone,
    props.accountForm.styleProfile,
    props.accountForm.visualStyle,
    props.accountForm.profileNotes,
  ];
  const completed = fields.filter((value) => String(value || "").trim()).length;
  return { completed, total: fields.length, percent: Math.round((completed / fields.length) * 100) };
});
function withCurrentOption(options: Array<{ label: string; value: string }>, value: unknown) {
  const current = String(value || "").trim();
  if (!current || options.some((option) => option.value === current)) return options;
  return [{ label: current, value: current }, ...options];
}
const domainSelectOptions = computed(() => withCurrentOption(domainOptions, props.accountForm.domain));
const audienceSelectOptions = computed(() => withCurrentOption(audienceOptions, props.accountForm.audience));
const languageSelectOptions = computed(() => withCurrentOption(languageOptions, props.accountForm.languageTag));
const personaSelectOptions = computed(() => props.personaQuickOptions.map((item) => ({
  label: String(item.label || item.name || item.value || ""),
  value: String(item.value || item.label || item.name || ""),
})).filter((item) => item.value).length ? props.personaQuickOptions.map((item) => ({
  label: String(item.label || item.name || item.value || ""),
  value: String(item.value || item.label || item.name || ""),
})).filter((item) => item.value) : fallbackPersonaOptions);
const toneSelectOptions = computed(() => props.toneQuickOptions.map((item) => ({
  label: String(item.label || item.value || ""),
  value: String(item.value || item.label || ""),
})).filter((item) => item.value).length ? props.toneQuickOptions.map((item) => ({
  label: String(item.label || item.value || ""),
  value: String(item.value || item.label || ""),
})).filter((item) => item.value) : fallbackToneOptions);

function handleConnectionChanged() {
  emit("connection-changed");
}
</script>

<template>
  <div class="account-config-editor-panel">
    <header class="account-config-editor-head">
      <div>
        <span>{{ platformName }}</span>
        <strong>通用账号画像</strong>
        <span class="account-profile-purpose">这套画像适用于当前账号在图文、图片、视频和音频创作中的匹配与默认生成。</span>
      </div>
      <div class="account-profile-completion" aria-label="画像完整度">
        <span>画像完整度</span>
        <strong>{{ profileCompletion.percent }}%</strong>
        <small>{{ profileCompletion.completed }}/{{ profileCompletion.total }} 项</small>
      </div>
    </header>

    <AppForm layout="vertical" class="account-config-form">
      <section class="config-row account-config-identity-row">
        <div class="config-row-head">
          <strong>账号信息</strong>
          <AppTooltip title="这里维护账号名称和默认署名；连接凭据单独配置，不属于账号画像。">
            <HelpCircle class="section-help-icon" />
          </AppTooltip>
        </div>
        <div class="form-grid-ant compact-form-grid">
          <AppFormItem>
            <template #label>账号名称</template>
            <AppInput :value="accountForm.name" size="large" @update:value="emit('update-account-field', 'name', $event)" />
          </AppFormItem>
          <AppFormItem>
            <template #label>{{ accountIdentityLabel }}</template>
            <AppInput
              :value="accountForm.wechatAppId"
              size="large"
              :disabled="loading || saving || Boolean(accountForm.accountId)"
              placeholder="填写平台账号标识"
              @update:value="emit('update-account-field', 'wechatAppId', $event)"
            />
          </AppFormItem>
          <AppFormItem>
            <template #label>默认署名</template>
            <AppInput :value="accountForm.wechatAuthor" size="large" @update:value="emit('update-account-field', 'wechatAuthor', $event)" />
          </AppFormItem>
        </div>
      </section>

      <section class="config-row">
        <div class="config-row-head">
          <strong>定位与受众</strong>
          <span class="config-purpose-badge">用于匹配</span>
          <AppTooltip title="用于账号匹配、热点推荐和确定内容的解释深度。">
            <HelpCircle class="section-help-icon" />
          </AppTooltip>
        </div>
        <div class="form-grid-ant compact-form-grid">
          <AppFormItem>
            <template #label>账号定位</template>
            <AppInput :value="accountForm.positioning" size="large" placeholder="比如：帮助普通人看懂 AI 工具" @update:value="emit('update-account-field', 'positioning', $event)" />
          </AppFormItem>
          <AppFormItem>
            <template #label>主要领域</template>
            <AppSelect class="account-config-select-trigger" :value="accountForm.domain" size="large" :options="domainSelectOptions" placeholder="选择主要领域" :popup-class-name="accountSelectPopupClass" @update:value="emit('update-account-field', 'domain', $event)" />
          </AppFormItem>
          <AppFormItem class="span-2">
            <template #label>内容方向</template>
            <AppTextarea class="account-content-textarea" :value="accountForm.topics" :rows="3" :placeholder="topicsPlaceholder" @update:value="emit('update-account-field', 'topics', $event)" />
          </AppFormItem>
          <AppFormItem>
            <template #label>目标受众</template>
            <AppSelect class="account-config-select-trigger" :value="accountForm.audience" size="large" :options="audienceSelectOptions" :placeholder="audiencePlaceholder" :popup-class-name="accountSelectPopupClass" @update:value="emit('update-account-field', 'audience', $event)" />
          </AppFormItem>
          <AppFormItem>
            <template #label>主要语言</template>
            <AppSelect class="account-config-select-trigger" :value="accountForm.languageTag" size="large" :options="languageSelectOptions" placeholder="选择主要语言" :popup-class-name="accountSelectPopupClass" @update:value="emit('update-account-field', 'languageTag', $event)" />
          </AppFormItem>
        </div>
      </section>

      <section class="config-row">
        <div class="config-row-head">
          <strong>表达与视觉</strong>
          <span class="config-purpose-badge config-purpose-badge--generate">用于生成</span>
          <AppTooltip title="按目标内容形式选择性使用：文字使用写作偏好，视频使用口播和视觉偏好，图片使用视觉偏好。">
            <HelpCircle class="section-help-icon" />
          </AppTooltip>
        </div>
        <div class="form-grid-ant compact-form-grid">
          <AppFormItem>
            <template #label>写作人格</template>
            <AppSelect class="account-config-select-trigger" :value="accountForm.writingPersona" size="large" :options="personaSelectOptions" placeholder="选择写作人格" :popup-class-name="accountSelectPopupClass" @update:value="emit('update-account-field', 'writingPersona', $event)" />
          </AppFormItem>
          <AppFormItem>
            <template #label>默认语气</template>
            <AppSelect class="account-config-select-trigger" :value="accountForm.tone" size="large" :options="toneSelectOptions" placeholder="选择默认语气" :popup-class-name="accountSelectPopupClass" @update:value="emit('update-account-field', 'tone', $event)" />
          </AppFormItem>
          <AppFormItem>
            <template #label>写作风格</template>
            <AppSelect class="account-config-select-trigger" :value="accountForm.styleProfile" size="large" :options="styleOptions" :placeholder="styleProfilePlaceholder" :popup-class-name="accountSelectPopupClass" @update:value="emit('update-account-field', 'styleProfile', $event)" />
          </AppFormItem>
          <AppFormItem>
            <template #label>视觉风格</template>
            <AppSelect class="account-config-select-trigger" :value="accountForm.visualStyle" size="large" :options="visualOptions" placeholder="选择视觉风格" :popup-class-name="accountSelectPopupClass" @update:value="emit('update-account-field', 'visualStyle', $event)" />
          </AppFormItem>
        </div>
      </section>

      <section class="config-row config-row--boundary">
        <div class="config-row-head">
          <strong>编辑规则</strong>
          <span class="config-purpose-badge config-purpose-badge--constraint">用于约束</span>
          <AppTooltip title="这是跨平台、跨内容形式都适用的默认编辑规则；本次创作的要求可以覆盖它。">
            <HelpCircle class="section-help-icon" />
          </AppTooltip>
        </div>
        <div class="form-grid-ant compact-form-grid">
          <AppFormItem>
            <template #label>禁止内容预设</template>
            <AppSelect class="account-config-select-trigger" :value="accountForm.avoidTerms" :options="boundaryOptions" placeholder="选择默认禁止项" :popup-class-name="accountSelectPopupClass" @update:value="emit('update-account-field', 'avoidTerms', $event)" />
          </AppFormItem>
          <AppFormItem>
            <template #label>事实与引用要求</template>
            <AppSelect class="account-config-select-trigger" :value="accountForm.mustPreserve" :options="factOptions" placeholder="选择默认核验方式" :popup-class-name="accountSelectPopupClass" @update:value="emit('update-account-field', 'mustPreserve', $event)" />
          </AppFormItem>
          <AppFormItem class="span-2">
            <template #label>补充规则</template>
            <AppTextarea class="account-content-textarea" :value="accountForm.profileNotes" :rows="3" :placeholder="notesPlaceholder" @update:value="emit('update-account-field', 'profileNotes', $event)" />
          </AppFormItem>
        </div>
      </section>

      <section class="config-row account-connection-drawer">
        <div class="config-row-head">
          <strong>平台连接</strong>
          <span class="config-purpose-badge config-purpose-badge--platform">独立于画像</span>
          <AppTooltip title="连接方式由平台能力决定，支持授权、Secret、Token 或客户端接力；这里只显示当前平台已部署的连接方案。">
            <HelpCircle class="section-help-icon" />
          </AppTooltip>
        </div>
        <AccountConnectionPanel
          :workspace-id="workspaceId"
          :account-id="accountForm.accountId ?? null"
          :reported-identity="accountForm.wechatAppId || ''"
          :secret-draft="accountForm.wechatSecret || ''"
          :disabled="saving || loading"
          @changed="handleConnectionChanged"
        />
      </section>

      <footer class="account-config-footer">
        <AppButton class="account-config-footer-action" @click="emit('cancel')">返回</AppButton>
        <AppButton class="account-config-footer-action" type="primary" :loading="saving" :disabled="loading" @click="emit('save')">{{ accountFormMode === "new" ? `创建${platformName}` : "保存" }}</AppButton>
      </footer>
    </AppForm>
  </div>
</template>

<style scoped src="../styles/AccountConfigEditor.css"></style>
