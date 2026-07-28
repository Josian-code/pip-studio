<script setup lang="ts">
import { computed } from "vue";
import { LockKeyhole, Mail, Smartphone } from "lucide-vue-next";

import { buildPublicAssetUrl } from "@/shared/config";
import { AppButton } from "@/shared/ui";
import type { SettingsPayload } from "../api";

type IdentityForm = {
  name: string;
  password: string;
  confirmPassword: string;
};

type LooseRecord = Record<string, unknown>;

const props = defineProps<{
  identityForm: IdentityForm;
  payload: SettingsPayload;
  saving: boolean;
}>();

const emit = defineEmits<{
  (event: "profile-action", action: string): void;
  (event: "save-identity"): void;
  (event: "update:identityConfirmPassword", value: string): void;
  (event: "update:identityName", value: string): void;
  (event: "update:identityPassword", value: string): void;
}>();

function asRecord(value: unknown): LooseRecord {
  return value && typeof value === "object" ? (value as LooseRecord) : {};
}

function cleanText(value: unknown) {
  return typeof value === "string" || typeof value === "number" ? String(value).trim() : "";
}

function firstText(...values: unknown[]) {
  for (const value of values) {
    const text = cleanText(value);
    if (text) return text;
  }
  return "";
}

function maskPhone(value: string) {
  const digits = value.replace(/\D/g, "");
  if (digits.length < 7) return value;
  return `${digits.slice(0, 3)} **** ${digits.slice(-4)}`;
}

function maskEmail(value: string) {
  const [name = "", domain = ""] = value.split("@");
  if (!name || !domain) return value;
  if (name.length <= 2) return `${name.slice(0, 1)}***@${domain}`;
  return `${name.slice(0, 2)}***${name.slice(-1)}@${domain}`;
}

function formatDate(value: unknown) {
  const text = cleanText(value);
  if (!text) return "";
  const date = new Date(text);
  if (Number.isNaN(date.getTime())) {
    return text.slice(0, 10);
  }
  const pad = (num: number) => String(num).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function currentDeviceName() {
  if (typeof navigator === "undefined") return "当前浏览器";
  const ua = navigator.userAgent;
  const browser = ua.includes("Edg/")
    ? "Microsoft Edge"
    : ua.includes("Chrome/")
      ? "Chrome"
      : ua.includes("Safari/")
        ? "Safari"
        : ua.includes("Firefox/")
          ? "Firefox"
          : "浏览器";
  const system = ua.includes("Mac OS X")
    ? "macOS"
    : ua.includes("Windows")
      ? "Windows"
      : ua.includes("Android")
        ? "Android"
        : ua.includes("iPhone") || ua.includes("iPad")
          ? "iOS"
          : "Web";
  return `${browser} ${system}`;
}

const userRecord = computed(() => asRecord(props.payload.user));
const sessionRecord = computed(() => asRecord(props.payload.session));
const sessionUserRecord = computed(() => asRecord(sessionRecord.value["user"]));
const activeWorkspace = computed(() => asRecord(sessionRecord.value["activeWorkspace"]));

const username = computed(() =>
  firstText(
    userRecord.value["username"],
    userRecord.value["name"],
    sessionUserRecord.value["username"],
    sessionUserRecord.value["name"],
    props.identityForm.name,
    "未设置"
  )
);
const displayName = computed(() =>
  firstText(userRecord.value["nickname"], sessionUserRecord.value["nickname"], "未设置")
);
const avatarUrl = computed(() =>
  firstText(
    userRecord.value["avatarUrl"],
    userRecord.value["avatar"],
    sessionUserRecord.value["avatarUrl"],
    sessionUserRecord.value["avatar"]
  )
);
const userInitial = computed(() =>
  firstText(displayName.value === "未设置" ? "" : displayName.value, username.value, "P").slice(0, 1).toUpperCase()
);
const phoneText = computed(() =>
  firstText(userRecord.value["phone"], userRecord.value["mobile"], sessionUserRecord.value["phone"], "未绑定")
);
const emailText = computed(() =>
  firstText(userRecord.value["email"], sessionUserRecord.value["email"], sessionRecord.value["email"], "未绑定")
);
const displayPhone = computed(() => (phoneText.value === "未绑定" ? phoneText.value : maskPhone(phoneText.value)));
const displayEmail = computed(() => (emailText.value === "未绑定" ? emailText.value : maskEmail(emailText.value)));
const profileIntro = computed(() =>
  firstText(
    userRecord.value["bio"],
    userRecord.value["intro"],
    userRecord.value["description"],
    userRecord.value["signature"],
    "未设置"
  )
);
const subscriptionName = computed(() =>
  firstText(
    userRecord.value["subscriptionName"],
    userRecord.value["membershipName"],
    userRecord.value["planName"],
    sessionRecord.value["membershipName"],
    sessionRecord.value["planName"],
    "基础版"
  )
);
const subscriptionExpiresAt = computed(
  () =>
    formatDate(
      firstText(
        userRecord.value["subscriptionExpiresAt"],
        userRecord.value["membershipExpiresAt"],
        userRecord.value["planExpiresAt"],
        sessionRecord.value["subscriptionExpiresAt"],
        sessionRecord.value["membershipExpiresAt"],
        sessionRecord.value["planExpiresAt"]
      )
    ) || "暂无到期日期"
);
const currentDevice = computed(() => currentDeviceName());
const currentDeviceTime = computed(() => firstText(sessionRecord.value["loginAt"], sessionRecord.value["lastLoginAt"], "当前会话"));
const wechatLogo = buildPublicAssetUrl("assets/images/account-assets/wechat.png");
const qqLogo = buildPublicAssetUrl("assets/images/account-assets/qq.png");
const inviteLink = computed(() =>
  firstText(
    userRecord.value["inviteLink"],
    userRecord.value["invitationUrl"],
    sessionRecord.value["inviteLink"],
    activeWorkspace.value["inviteLink"],
    "邀请链接待生成"
  )
);
const wechatBound = computed(() =>
  Boolean(firstText(userRecord.value["wechatOpenId"], userRecord.value["wechatUnionId"], userRecord.value["wechatName"]))
);
const qqBound = computed(() => Boolean(firstText(userRecord.value["qqOpenId"], userRecord.value["qqName"])));
</script>

<template>
  <section class="account-profile-page" aria-label="我的账户">
    <header class="account-profile-title">
      <h1>我的账户</h1>
      <p>管理个人资料、订阅、安全、设备和邀请。</p>
    </header>

    <div class="account-profile-grid">
      <section class="account-profile-section studio-card-base account-profile-section--basic" aria-label="基本信息">
        <div class="account-profile-section-head">
          <div class="account-profile-section-title">
            <h2>基本信息</h2>
            <p>资料会同步到工作台身份展示。</p>
          </div>
        </div>

        <div class="account-profile-basic">
          <div class="account-profile-avatar-pane">
            <span class="account-profile-avatar" aria-hidden="true">
              <img v-if="avatarUrl" :src="avatarUrl" alt="" draggable="false" />
              <strong v-else>{{ userInitial }}</strong>
            </span>
            <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'avatar')">
              更换头像
            </AppButton>
          </div>

          <div class="account-profile-field-list">
            <div class="account-profile-field-row">
              <span class="account-profile-field-label">用户名</span>
              <span class="account-profile-field-value">{{ username }}</span>
              <span class="account-profile-static-action">不可修改</span>
            </div>
            <div class="account-profile-field-row">
              <span class="account-profile-field-label">昵称</span>
              <span class="account-profile-field-value" :class="{ muted: displayName === '未设置' }">
                {{ displayName }}
              </span>
              <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'nickname')">
                修改
              </AppButton>
            </div>
            <div class="account-profile-field-row">
              <span class="account-profile-field-label">手机号</span>
              <span class="account-profile-field-value">{{ displayPhone }}</span>
              <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'phone')">
                {{ phoneText === "未绑定" ? "绑定" : "更换" }}
              </AppButton>
            </div>
            <div class="account-profile-field-row">
              <span class="account-profile-field-label">邮箱</span>
              <span class="account-profile-field-value">{{ displayEmail }}</span>
              <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'email')">
                {{ emailText === "未绑定" ? "绑定" : "更换" }}
              </AppButton>
            </div>
            <div class="account-profile-field-row">
              <span class="account-profile-field-label">个人简介</span>
              <span class="account-profile-field-value" :class="{ muted: profileIntro === '未设置' }">
                {{ profileIntro }}
              </span>
              <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'intro')">
                编辑
              </AppButton>
            </div>
          </div>
        </div>
      </section>

      <section class="account-profile-section studio-card-base account-profile-section--plan" aria-label="账号权益">
        <div class="account-profile-section-head">
          <div class="account-profile-section-title">
            <h2>账号权益</h2>
            <p>当前订阅级别和到期时间。</p>
          </div>
        </div>
        <div class="account-profile-info-rows">
          <div class="account-profile-info-row">
            <span class="account-profile-field-label">订阅级别</span>
            <span class="account-profile-field-value">{{ subscriptionName }}</span>
            <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'subscription')">
              升级
            </AppButton>
          </div>
          <div class="account-profile-info-row">
            <span class="account-profile-field-label">到期日期</span>
            <span class="account-profile-field-value">{{ subscriptionExpiresAt }}</span>
            <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'renew')">
              续费
            </AppButton>
          </div>
        </div>
      </section>

      <section class="account-profile-section studio-card-base account-profile-section--security" aria-label="账号安全">
        <div class="account-profile-section-head">
          <div class="account-profile-section-title">
            <h2>账号安全</h2>
            <p>登录验证和密码管理。</p>
          </div>
        </div>
        <div class="account-profile-security-rows">
          <div class="account-profile-info-row account-profile-info-row--security">
            <span class="account-profile-security-icon" aria-hidden="true">
              <Smartphone :size="16" :stroke-width="2.2" />
            </span>
            <span class="account-profile-field-label">手机号</span>
            <span class="account-profile-field-value">{{ displayPhone }}</span>
            <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'phone')">
              {{ phoneText === "未绑定" ? "绑定手机号" : "更换手机号" }}
            </AppButton>
          </div>
          <div class="account-profile-info-row account-profile-info-row--security">
            <span class="account-profile-security-icon" aria-hidden="true">
              <Mail :size="16" :stroke-width="2.2" />
            </span>
            <span class="account-profile-field-label">邮箱</span>
            <span class="account-profile-field-value">{{ displayEmail }}</span>
            <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'email')">
              {{ emailText === "未绑定" ? "绑定邮箱" : "更换邮箱" }}
            </AppButton>
          </div>
          <div class="account-profile-info-row account-profile-info-row--security">
            <span class="account-profile-security-icon" aria-hidden="true">
              <LockKeyhole :size="16" :stroke-width="2.2" />
            </span>
            <span class="account-profile-field-label">密码</span>
            <span class="account-profile-field-value">已设置</span>
            <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'password')">
              更换密码
            </AppButton>
          </div>

          <div class="account-profile-social-group" aria-label="社交账号绑定">
            <h3>社交账号绑定</h3>
            <div class="account-profile-social-list">
              <button
                class="account-profile-social-card account-profile-social-card--wechat"
                :class="{ 'is-bound': wechatBound }"
                type="button"
                :aria-label="wechatBound ? '解绑微信' : '绑定微信'"
                @click="emit('profile-action', 'wechat')"
              >
                <span class="account-profile-social-orb" aria-hidden="true">
                  <img :src="wechatLogo" alt="" draggable="false" />
                  <span class="account-profile-social-mask">{{ wechatBound ? "解绑" : "绑定" }}</span>
                </span>
                <span class="account-profile-social-label">微信</span>
              </button>
              <button
                class="account-profile-social-card account-profile-social-card--qq"
                :class="{ 'is-bound': qqBound }"
                type="button"
                :aria-label="qqBound ? '解绑QQ' : '绑定QQ'"
                @click="emit('profile-action', 'qq')"
              >
                <span class="account-profile-social-orb" aria-hidden="true">
                  <img :src="qqLogo" alt="" draggable="false" />
                  <span class="account-profile-social-mask">{{ qqBound ? "解绑" : "绑定" }}</span>
                </span>
                <span class="account-profile-social-label">QQ</span>
              </button>
            </div>
          </div>
        </div>
      </section>

      <section class="account-profile-section studio-card-base account-profile-section--devices" aria-label="设备管理">
        <div class="account-profile-section-head">
          <div class="account-profile-section-title">
            <h2>设备管理</h2>
            <p>最多允许 10 台设备登录。</p>
          </div>
        </div>
        <div class="account-profile-device-list">
          <div class="account-profile-device-row">
            <div class="account-profile-device-name">
              <strong>{{ currentDevice }}</strong>
              <span>{{ currentDeviceTime }}</span>
            </div>
            <span class="account-profile-device-status">当前设备</span>
          </div>
          <div class="account-profile-device-row">
            <div class="account-profile-device-name">
              <strong>其他登录设备</strong>
              <span>设备列表待接入</span>
            </div>
            <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'devices')">
              下线
            </AppButton>
          </div>
        </div>
      </section>

      <section class="account-profile-section studio-card-base account-profile-section--invite" aria-label="邀请链接">
        <div class="account-profile-section-head">
          <div class="account-profile-section-title">
            <h2>邀请链接</h2>
            <p>邀请加入后会记录到当前工作区。</p>
          </div>
        </div>
        <div class="account-profile-invite-row">
          <span class="account-profile-field-label">我的邀请链接</span>
          <div class="account-profile-readonly-input">
            <span>{{ inviteLink }}</span>
          </div>
          <AppButton class="account-profile-outline-button" @click="emit('profile-action', 'invite')">复制</AppButton>
          <AppButton type="text" class="account-profile-link-button" @click="emit('profile-action', 'invite-records')">
            邀请记录
          </AppButton>
        </div>
      </section>

      <section class="account-profile-section studio-card-base account-profile-section--danger" aria-label="关闭账号">
        <div class="account-profile-section-head">
          <div class="account-profile-section-title">
            <h2>关闭账号</h2>
            <p>注销后该登录身份将不可用，必要审计记录按平台规则处理。</p>
          </div>
        </div>
        <AppButton
          danger
          class="account-profile-outline-button account-profile-outline-button--danger"
          @click="emit('profile-action', 'deactivate')"
        >
          继续注销此账号
        </AppButton>
      </section>
    </div>
  </section>
</template>

<style scoped src="../styles/AccountProfileSettingsPanel.css"></style>
