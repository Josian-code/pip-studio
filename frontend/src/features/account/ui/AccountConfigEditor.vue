<script setup lang="ts">
import { computed, markRaw, ref } from "vue";
import type { Component } from "vue";
import { FileText, HelpCircle, ImageIcon, Mic2, Video } from "lucide-vue-next";

import {
  AppAutoComplete,
  AppButton,
  AppForm,
  AppFormItem,
  AppInput,
  AppInputNumber,
  AppInputPassword,
  AppSelect,
  AppSwitch,
  AppTextarea,
  AppTooltip,
} from "@/shared/ui";
import {
  ACCOUNT_AUDIENCE_OPTIONS as audienceOptions,
  ACCOUNT_AUDIENCE_PLACEHOLDER as audiencePlaceholder,
  ACCOUNT_CUSTOM_STICKER_RATIO as customStickerRatio,
  ACCOUNT_FIELD_HELP as accountFieldHelp,
  ACCOUNT_MAX_STICKER_IMAGE_SIZE as maxStickerImageSize,
  ACCOUNT_MIN_STICKER_IMAGE_SIZE as minStickerImageSize,
  ACCOUNT_NOTES_PLACEHOLDER as notesPlaceholder,
  ACCOUNT_STICKER_CAPTION_WORD_OPTIONS as stickerCaptionWordOptions,
  ACCOUNT_STICKER_COUNT_OPTIONS as stickerImageCountOptions,
  ACCOUNT_STICKER_SIZE_PRESET_OPTIONS as stickerSizePresetOptions,
  ACCOUNT_STYLE_PROFILE_PLACEHOLDER as styleProfilePlaceholder,
  ACCOUNT_TAIL_RISK_MODE_OPTIONS as tailRiskModeOptions,
  ACCOUNT_TOPICS_PLACEHOLDER as topicsPlaceholder,
  DEFAULT_FOLLOW_TEXT,
  DEFAULT_RISK_TEXT,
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
  wechatAuthor?: string | undefined;
  wechatAppId?: string | undefined;
  wechatSecret?: string | undefined;
  writingPersona?: string | undefined;
  defaultTheme?: string | undefined;
  audience?: string | undefined;
  tone?: string | undefined;
  topics?: string | undefined;
  styleProfile?: string | undefined;
  notes?: string | undefined;
  stickerDefaultImageCount?: number | undefined;
  stickerDefaultRatioPreset?: string | undefined;
  stickerDefaultWidth?: number | undefined;
  stickerDefaultHeight?: number | undefined;
  stickerDefaultCaptionWords?: number | undefined;
  stickerNotes?: string | undefined;
}

type TailConfig = {
  followEnabled?: boolean | undefined;
  followText?: string | undefined;
  riskMode?: string | undefined;
  riskText?: string | undefined;
};

type WechatSceneOption = {
  accent: string;
  icon: Component;
  label: string;
  value: AccountConfigTab;
};

const wechatSceneOptions: WechatSceneOption[] = [
  { value: "wechat", label: "文章", icon: markRaw(FileText), accent: "#2bbf76" },
  { value: "sticker", label: "贴图", icon: markRaw(ImageIcon), accent: "#2f8cff" },
  { value: "video", label: "视频", icon: markRaw(Video), accent: "#f59f3a" },
  { value: "podcast", label: "播客", icon: markRaw(Mic2), accent: "#3f9fd8" },
];
const defaultWechatScene = wechatSceneOptions[0] as WechatSceneOption;

const accountConfigTab = defineModel<AccountConfigTab>("accountConfigTab", {
  default: "wechat",
});

interface AccountConfigEditorProps {
  workspaceId?: string | number | null | undefined;
  accountForm: AccountForm;
  tailConfig: TailConfig;
  accountFormMode?: string | undefined;
  saving?: boolean | undefined;
  loading?: boolean | undefined;
  themeOptions?: SelectOption[] | undefined;
  personaQuickOptions?: SelectOption[] | undefined;
  toneQuickOptions?: SelectOption[] | undefined;
}

const props = withDefaults(defineProps<AccountConfigEditorProps>(), {
  workspaceId: null,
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
  "update-tail-field": [field: keyof TailConfig, value: unknown];
}>();

const connectionIdentityLocked = ref(true);
const accountSelectPopupClass = "account-config-select-dropdown";
const themeSelectOptions = computed(() =>
  props.themeOptions
    .map((item) => {
      const value = String(item.name || item.value || item.label || "");
      return {
        colors: item.colors || {},
        description: item.description || "",
        label: item.label || item.name || value,
        name: item.name,
        summary: item.summary || "",
        value,
      };
    })
    .filter((item) => item.value !== "")
);
const activeScene = computed<WechatSceneOption>(
  () => wechatSceneOptions.find((item) => item.value === accountConfigTab.value) || defaultWechatScene
);
const showAccountConfigFooter = computed(() => accountConfigTab.value === "wechat" || accountConfigTab.value === "sticker");

function themeOptionPreviewStyle(option: SelectOption): Record<string, string> {
  const colors = option.colors || {};
  return {
    "--theme-preview-bg": colorValue(colors, "background", "#ffffff"),
    "--theme-preview-primary": colorValue(colors, "primary", "#2563eb"),
    "--theme-preview-secondary": colorValue(colors, "secondary", "#3b82f6"),
    "--theme-preview-text": colorValue(colors, "text", "#111827"),
    "--theme-preview-text-light": colorValue(colors, "textLight", "#6b7280"),
    "--theme-preview-quote": colorValue(colors, "quoteBg", "#f5f7fb"),
    "--theme-preview-quote-border": colorValue(colors, "quoteBorder", "#d8dee9"),
  };
}

function selectScene(value: AccountConfigTab) {
  accountConfigTab.value = value;
}

function helpText(key: string) {
  return accountFieldHelp[key as keyof typeof accountFieldHelp] || "";
}

function colorValue(colors: Record<string, string>, key: string, fallback: string) {
  const value = colors[key];
  return typeof value === "string" && value.trim() ? value.trim() : fallback;
}

function handleConnectionChanged() {
  // 连接确认成功后只保留服务端脱敏占位符，绝不把 Secret 留在普通表单状态里。
  emit("update-account-field", "wechatSecret", "***");
  emit("connection-changed");
}

</script>

<template>
  <div class="account-config-editor-panel">
    <div class="account-config-editor-head">
      <div>
        <span>微信公众号</span>
        <strong>{{ activeScene.label }}配置</strong>
      </div>
    </div>

    <div class="wechat-scene-nav" role="tablist" aria-label="微信公众号场景类型">
      <button
        v-for="item in wechatSceneOptions"
        :key="item.value"
        type="button"
        class="wechat-scene-button"
        :class="{ active: accountConfigTab === item.value }"
        :style="{ '--scene-accent': item.accent }"
        role="tab"
        :aria-selected="accountConfigTab === item.value"
        @click="selectScene(item.value)"
      >
        <component :is="item.icon" />
        <span>{{ item.label }}</span>
      </button>
    </div>

    <AppForm layout="vertical" class="account-config-form">
      <div class="config-sections">
        <div v-show="showAccountConfigFooter" class="account-config-canvas">
          <section class="config-row">
            <div class="config-row-head">
              <strong>基础信息</strong>
            </div>
            <div class="form-grid-ant compact-form-grid">
              <AppFormItem>
                <template #label>公众号名称</template>
                <AppInput
                  :value="accountForm.name"
                  size="large"
                  @update:value="emit('update-account-field', 'name', $event)"
                />
              </AppFormItem>
              <AppFormItem>
                <template #label>作者</template>
                <AppInput
                  :value="accountForm.wechatAuthor"
                  size="large"
                  @update:value="emit('update-account-field', 'wechatAuthor', $event)"
                />
              </AppFormItem>
              <AppFormItem class="appid-field">
                <template #label>
                  <span class="field-label-help">
                    AppID
                    <AppTooltip :title="helpText('wechatAppId')">
                      <HelpCircle />
                    </AppTooltip>
                  </span>
                </template>
                <AppInput
                  :value="accountForm.wechatAppId"
                  :disabled="loading || saving || (Boolean(accountForm.accountId) && connectionIdentityLocked)"
                  size="large"
                  @update:value="emit('update-account-field', 'wechatAppId', $event)"
                />
              </AppFormItem>
              <AppFormItem class="secret-field">
                <template #label>
                  <span class="field-label-help">
                    Secret
                    <AppTooltip :title="helpText('wechatSecret')">
                      <HelpCircle />
                    </AppTooltip>
                  </span>
                </template>
                <AppInputPassword
                  :value="accountForm.wechatSecret"
                  size="large"
                  autocomplete="new-password"
                  placeholder="保存后在账号连接中确认配置"
                  @update:value="emit('update-account-field', 'wechatSecret', $event)"
                />
              </AppFormItem>
            </div>
          </section>

          <AccountConnectionPanel
            :workspace-id="workspaceId"
            :account-id="accountForm.accountId ?? null"
            :reported-identity="accountForm.wechatAppId || ''"
            :secret-draft="accountForm.wechatSecret || ''"
            :disabled="saving || loading"
            @identity-locked="connectionIdentityLocked = $event"
            @changed="handleConnectionChanged"
          />
        </div>

        <div v-show="accountConfigTab === 'wechat'" class="account-config-canvas">
          <section class="config-row">
            <div class="config-row-head">
              <strong>写作设定</strong>
              <span>定义由谁来写、以什么口气写，以及默认排版和读者对象。</span>
            </div>
            <div class="form-grid-ant compact-form-grid">
              <AppFormItem class="span-2">
                <template #label>写作人格（谁在写）</template>
                <AppAutoComplete
                  class="account-config-select-trigger"
                  :value="accountForm.writingPersona"
                  size="large"
                  :options="personaQuickOptions"
                  placeholder="比如：行业观察者 / 实战操盘手 / 老师型讲解员"
                  :popup-class-name="accountSelectPopupClass"
                  @update:value="emit('update-account-field', 'writingPersona', $event)"
                />
              </AppFormItem>
              <AppFormItem class="span-2">
                <template #label>默认模板</template>
                <AppSelect
                  class="account-config-select-trigger"
                  :value="accountForm.defaultTheme"
                  size="large"
                  :options="themeSelectOptions"
                  :popup-class-name="accountSelectPopupClass"
                  @update:value="emit('update-account-field', 'defaultTheme', $event)"
                >
                  <template #option="{ option, label }">
                    <span class="account-template-option" :style="themeOptionPreviewStyle(option)">
                      <span class="account-template-option-label">{{ label }}</span>
                      <small class="account-template-hover-preview">
                        <span class="account-template-hover-sheet" aria-hidden="true">
                          <i></i>
                          <strong></strong>
                          <span></span>
                          <span></span>
                          <em></em>
                        </span>
                        <span class="account-template-hover-copy">
                          <strong>{{ label }}</strong>
                          <span>{{ option.description || option.summary || "适合公众号图文排版的默认模板。" }}</span>
                        </span>
                      </small>
                    </span>
                  </template>
                </AppSelect>
              </AppFormItem>
              <AppFormItem class="span-2">
                <template #label>目标读者</template>
                <AppAutoComplete
                  class="account-config-select-trigger"
                  :value="accountForm.audience"
                  size="large"
                  :options="audienceOptions"
                  :placeholder="audiencePlaceholder"
                  :popup-class-name="accountSelectPopupClass"
                  @update:value="emit('update-account-field', 'audience', $event)"
                />
              </AppFormItem>
              <AppFormItem class="span-2">
                <template #label>写作语气</template>
                <AppAutoComplete
                  class="account-config-select-trigger"
                  :value="accountForm.tone"
                  size="large"
                  :options="toneQuickOptions"
                  placeholder="比如：客观理性 / 克制冷静 / 像懂行朋友聊天"
                  :popup-class-name="accountSelectPopupClass"
                  @update:value="emit('update-account-field', 'tone', $event)"
                />
              </AppFormItem>
            </div>
          </section>

          <section class="config-row">
            <div class="config-row-head">
              <strong>内容设定</strong>
              <span>告诉系统这个号主要写什么、偏什么文风，以及长期遵守的约束。</span>
            </div>
            <div class="form-grid-ant stacked-form-grid">
              <AppFormItem class="span-2">
                <template #label>主题方向（你主要写什么）</template>
                <AppTextarea
                  class="account-content-textarea"
                  :value="accountForm.topics"
                  :rows="5"
                  :placeholder="topicsPlaceholder"
                  @update:value="emit('update-account-field', 'topics', $event)"
                />
              </AppFormItem>
              <AppFormItem class="span-2">
                <template #label>风格说明（你希望它怎么写）</template>
                <AppTextarea
                  class="account-content-textarea"
                  :value="accountForm.styleProfile"
                  :rows="5"
                  :placeholder="styleProfilePlaceholder"
                  @update:value="emit('update-account-field', 'styleProfile', $event)"
                />
              </AppFormItem>
              <AppFormItem class="span-2">
                <template #label>额外约束（补充要求）</template>
                <AppTextarea
                  class="account-content-textarea"
                  :value="accountForm.notes"
                  :rows="5"
                  :placeholder="notesPlaceholder"
                  @update:value="emit('update-account-field', 'notes', $event)"
                />
              </AppFormItem>
              <AppFormItem class="span-2">
                <template #label>关注提示</template>
                <AppSwitch
                  :checked="tailConfig.followEnabled"
                  checked-children="开启"
                  un-checked-children="关闭"
                  @update:checked="emit('update-tail-field', 'followEnabled', $event)"
                />
              </AppFormItem>
              <AppFormItem class="span-2">
                <template #label>关注提示文案</template>
                <AppTextarea
                  :value="tailConfig.followText"
                  :rows="2"
                  :placeholder="DEFAULT_FOLLOW_TEXT"
                  @update:value="emit('update-tail-field', 'followText', $event)"
                />
              </AppFormItem>
              <AppFormItem class="span-2">
                <template #label>风险提示</template>
                <AppSelect
                  class="account-config-select-trigger"
                  :value="tailConfig.riskMode"
                  size="large"
                  :options="tailRiskModeOptions"
                  :popup-class-name="accountSelectPopupClass"
                  @update:value="emit('update-tail-field', 'riskMode', $event)"
                />
              </AppFormItem>
              <AppFormItem class="span-2">
                <template #label>风险提示文案</template>
                <AppTextarea
                  :value="tailConfig.riskText"
                  :rows="3"
                  :placeholder="DEFAULT_RISK_TEXT"
                  @update:value="emit('update-tail-field', 'riskText', $event)"
                />
              </AppFormItem>
            </div>
          </section>

        </div>

        <div v-show="accountConfigTab === 'sticker'" class="account-config-canvas">
          <section class="config-row">
            <div class="config-row-head">
              <strong>贴图默认值</strong>
              <span>控制贴图创作页默认采用的图片张数、图片尺寸、配文长度和创作注意点。</span>
            </div>
            <div class="form-grid-ant compact-form-grid sticker-default-grid">
              <AppFormItem label="默认图片张数">
                <AppSelect
                  class="account-config-select-trigger"
                  :value="accountForm.stickerDefaultImageCount"
                  size="large"
                  :options="stickerImageCountOptions"
                  :popup-class-name="accountSelectPopupClass"
                  @update:value="emit('update-account-field', 'stickerDefaultImageCount', $event)"
                />
              </AppFormItem>
              <AppFormItem label="默认图片尺寸">
                <AppSelect
                  class="account-config-select-trigger"
                  :value="accountForm.stickerDefaultRatioPreset"
                  size="large"
                  :options="stickerSizePresetOptions"
                  :popup-class-name="accountSelectPopupClass"
                  @update:value="emit('update-account-field', 'stickerDefaultRatioPreset', $event)"
                  @change="emit('set-sticker-size-from-ratio', $event)"
                />
              </AppFormItem>
              <div
                v-if="accountForm.stickerDefaultRatioPreset === customStickerRatio"
                class="settings-custom-size-row span-2"
              >
                <AppFormItem label="默认宽度 px">
                  <AppInputNumber
                    :value="accountForm.stickerDefaultWidth"
                    size="large"
                    :min="minStickerImageSize"
                    :max="maxStickerImageSize"
                    :precision="0"
                    @update:value="emit('update-account-field', 'stickerDefaultWidth', $event)"
                    @blur="emit('sync-sticker-custom-size')"
                  />
                </AppFormItem>
                <AppFormItem label="默认高度 px">
                  <AppInputNumber
                    :value="accountForm.stickerDefaultHeight"
                    size="large"
                    :min="minStickerImageSize"
                    :max="maxStickerImageSize"
                    :precision="0"
                    @update:value="emit('update-account-field', 'stickerDefaultHeight', $event)"
                    @blur="emit('sync-sticker-custom-size')"
                  />
                </AppFormItem>
              </div>
              <AppFormItem label="默认配文字数">
                <AppSelect
                  class="account-config-select-trigger"
                  :value="accountForm.stickerDefaultCaptionWords"
                  size="large"
                  :options="stickerCaptionWordOptions"
                  :popup-class-name="accountSelectPopupClass"
                  @update:value="emit('update-account-field', 'stickerDefaultCaptionWords', $event)"
                />
              </AppFormItem>
              <AppFormItem label="创作注意点" class="span-2">
                <AppTextarea
                  :value="accountForm.stickerNotes"
                  :rows="4"
                  placeholder="比如：图片要更生活化，不要像海报；配文少说教，多给可执行建议。"
                  @update:value="emit('update-account-field', 'stickerNotes', $event)"
                />
              </AppFormItem>
            </div>
          </section>

        </div>

        <div
          v-show="accountConfigTab === 'video' || accountConfigTab === 'podcast'"
          class="account-config-canvas"
          :style="{ '--scene-accent': activeScene.accent }"
        >
          <section class="config-coming-soon">
            <component :is="activeScene.icon" />
            <strong>{{ activeScene.label }}配置待接入</strong>
            <p>当前先保留微信公众号的场景入口，后续接入对应的素材、发布和任务配置后再开放。</p>
          </section>
        </div>
      </div>
      <div v-if="showAccountConfigFooter" class="account-config-footer">
        <AppButton class="account-config-footer-action" @click="emit('cancel')">
          返回
        </AppButton>
        <AppButton
          class="account-config-footer-action"
          type="primary"
          :loading="saving"
          :disabled="loading"
          @click="emit('save')"
        >
          {{ accountFormMode === "new" ? "创建公众号" : "保存" }}
        </AppButton>
      </div>
    </AppForm>
  </div>
</template>

<style scoped src="../styles/AccountConfigEditor.css"></style>
