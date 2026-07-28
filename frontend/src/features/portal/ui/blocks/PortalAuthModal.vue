<script setup lang="ts">
import { ArrowRight, Eye, EyeOff, X } from "lucide-vue-next";
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";

import type {
  PortalAuthField,
  PortalAuthFormErrors,
  PortalAuthFormState,
  PortalAuthMode,
} from "../../model/usePortalAuthRuntime";

import "../styles/portal-auth.css";

type PortalAuthModalProps = {
  errors: PortalAuthFormErrors;
  form: PortalAuthFormState;
  mode: PortalAuthMode;
  open: boolean;
  submitting: boolean;
};

const props = defineProps<PortalAuthModalProps>();

const emit = defineEmits<{
  close: [];
  submit: [];
  "switch-mode": [mode: PortalAuthMode];
  "update-field": [field: PortalAuthField, value: string];
}>();

const authLoginImageSrc = `${import.meta.env.BASE_URL}assets/images/portal-assets/auth/auth-login-entry.png`;
const authRegisterImageSrc = `${import.meta.env.BASE_URL}assets/images/portal-assets/auth/auth-register-entry.png`;
const brandIconSrc = `${import.meta.env.BASE_URL}assets/images/brand-assets/pip-brand-icon.png`;
const dialogRef = ref<HTMLElement | null>(null);
const passwordVisible = ref(false);
const confirmPasswordVisible = ref(false);
const layerPointerDown = ref<{ x: number; y: number } | null>(null);

const isRegister = computed(() => props.mode === "register");
const authImageSrc = computed(() => (isRegister.value ? authRegisterImageSrc : authLoginImageSrc));
const modeTitle = computed(() => (isRegister.value ? "创建账号" : "欢迎回来"));
const submitLabel = computed(() => (isRegister.value ? "完成注册" : "登录进入"));
const modeHint = computed(() => (isRegister.value ? "已有账号？切换到登录。" : "还没有账号？现在创建一个。"));
const alternativeMode = computed<PortalAuthMode>(() => (isRegister.value ? "login" : "register"));
const passwordInputType = computed(() => (passwordVisible.value ? "text" : "password"));
const confirmPasswordInputType = computed(() => (confirmPasswordVisible.value ? "text" : "password"));
const passwordToggleLabel = computed(() => (passwordVisible.value ? "隐藏密码" : "显示密码"));
const confirmPasswordToggleLabel = computed(() => (confirmPasswordVisible.value ? "隐藏确认密码" : "显示确认密码"));
function updateDocumentLock(open: boolean): void {
  const root = document.documentElement;
  if (open) {
    const scrollbarWidth = Math.max(0, window.innerWidth - root.clientWidth);
    root.style.setProperty("--portal-auth-scrollbar-compensation", `${scrollbarWidth}px`);
    root.classList.add("portal-auth-modal-open");
    return;
  }
  root.classList.remove("portal-auth-modal-open");
  root.style.removeProperty("--portal-auth-scrollbar-compensation");
}

function lockDocument(): void {
  updateDocumentLock(true);
}

function unlockDocument(): void {
  if (props.open) return;
  updateDocumentLock(false);
}

function isLayerPointerEvent(event: PointerEvent): boolean {
  return event.target === event.currentTarget;
}

function handleLayerPointerDown(event: PointerEvent): void {
  layerPointerDown.value = isLayerPointerEvent(event) ? { x: event.clientX, y: event.clientY } : null;
}

function handleLayerPointerUp(event: PointerEvent): void {
  const start = layerPointerDown.value;
  layerPointerDown.value = null;
  if (!start || !isLayerPointerEvent(event)) {
    return;
  }
  const deltaX = Math.abs(event.clientX - start.x);
  const deltaY = Math.abs(event.clientY - start.y);
  if (deltaX <= 4 && deltaY <= 4) {
    emit("close");
  }
}

function resetLayerPointerState(): void {
  layerPointerDown.value = null;
}

watch(
  () => props.open,
  async (open) => {
    if (open) {
      await nextTick();
      dialogRef.value?.focus();
      return;
    }
    resetLayerPointerState();
    passwordVisible.value = false;
    confirmPasswordVisible.value = false;
  }
);

watch(
  () => props.mode,
  () => {
    passwordVisible.value = false;
    confirmPasswordVisible.value = false;
  }
);

onBeforeUnmount(() => updateDocumentLock(false));
</script>

<template>
  <Transition
    name="portal-auth-motion"
    @before-enter="lockDocument"
    @before-leave="unlockDocument"
    @after-leave="unlockDocument"
  >
    <div
      v-if="open"
      class="portal-auth-layer"
      aria-hidden="false"
      @keydown.esc.stop.prevent="emit('close')"
      @pointercancel="resetLayerPointerState"
      @pointerdown="handleLayerPointerDown"
      @pointerup="handleLayerPointerUp"
    >
      <section
        ref="dialogRef"
        class="portal-auth-dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby="portalAuthTitle"
        tabindex="-1"
      >
        <button class="portal-auth-close" type="button" aria-label="关闭登录注册弹框" @click="emit('close')">
          <X :size="22" />
        </button>

        <div class="portal-auth-form-panel">
          <div class="portal-auth-brandline">
            <span class="portal-auth-brand-icon" aria-hidden="true">
              <img :src="brandIconSrc" alt="" draggable="false" />
            </span>
            <span>Pip Studio</span>
          </div>

          <div class="portal-auth-switch" aria-label="账号入口">
            <button type="button" :class="{ 'is-active': mode === 'login' }" @click="emit('switch-mode', 'login')">
              登录
            </button>
            <button
              type="button"
              :class="{ 'is-active': mode === 'register' }"
              @click="emit('switch-mode', 'register')"
            >
              注册
            </button>
          </div>

          <header class="portal-auth-head">
            <h2 id="portalAuthTitle">{{ modeTitle }}</h2>
          </header>

          <form class="portal-auth-form" novalidate @submit.prevent="emit('submit')">
            <label class="portal-auth-field" :class="{ 'has-error': errors.name }">
              <span class="portal-auth-field-label">
                <span>账号</span>
              </span>
              <input
                :value="form.name"
                type="text"
                name="username"
                autocomplete="username"
                spellcheck="false"
                inputmode="text"
                placeholder="邮箱或用户名"
                :aria-invalid="Boolean(errors.name)"
                :aria-describedby="errors.name ? 'portalAuthNameHelp' : undefined"
                @input="emit('update-field', 'name', ($event.target as HTMLInputElement).value)"
              />
              <small v-if="errors.name" id="portalAuthNameHelp" class="portal-auth-field-error">
                {{ errors.name }}
              </small>
            </label>

            <label class="portal-auth-field" :class="{ 'has-error': errors.password }">
              <span class="portal-auth-field-label">
                <span>密码</span>
              </span>
              <span class="portal-auth-password-control">
                <input
                  :value="form.password"
                  :autocomplete="isRegister ? 'new-password' : 'current-password'"
                  :type="passwordInputType"
                  name="password"
                  placeholder="输入密码"
                  :aria-invalid="Boolean(errors.password)"
                  :aria-describedby="errors.password ? 'portalAuthPasswordHelp' : undefined"
                  @input="emit('update-field', 'password', ($event.target as HTMLInputElement).value)"
                />
                <button
                  class="portal-auth-password-toggle"
                  type="button"
                  :aria-label="passwordToggleLabel"
                  :aria-pressed="passwordVisible"
                  @click="passwordVisible = !passwordVisible"
                >
                  <EyeOff v-if="passwordVisible" :size="18" />
                  <Eye v-else :size="18" />
                </button>
              </span>
              <small v-if="errors.password" id="portalAuthPasswordHelp" class="portal-auth-field-error">
                {{ errors.password }}
              </small>
            </label>

            <label v-if="isRegister" class="portal-auth-field" :class="{ 'has-error': errors.confirmPassword }">
              <span class="portal-auth-field-label">
                <span>确认密码</span>
              </span>
              <span class="portal-auth-password-control">
                <input
                  :value="form.confirmPassword"
                  :type="confirmPasswordInputType"
                  name="confirmPassword"
                  autocomplete="new-password"
                  placeholder="再次输入密码"
                  :aria-invalid="Boolean(errors.confirmPassword)"
                  :aria-describedby="errors.confirmPassword ? 'portalAuthConfirmHelp' : undefined"
                  @input="emit('update-field', 'confirmPassword', ($event.target as HTMLInputElement).value)"
                />
                <button
                  class="portal-auth-password-toggle"
                  type="button"
                  :aria-label="confirmPasswordToggleLabel"
                  :aria-pressed="confirmPasswordVisible"
                  @click="confirmPasswordVisible = !confirmPasswordVisible"
                >
                  <EyeOff v-if="confirmPasswordVisible" :size="18" />
                  <Eye v-else :size="18" />
                </button>
              </span>
              <small v-if="errors.confirmPassword" id="portalAuthConfirmHelp" class="portal-auth-field-error">
                {{ errors.confirmPassword }}
              </small>
            </label>

            <p v-if="errors.form" class="portal-auth-error" role="alert">{{ errors.form }}</p>

            <button class="portal-auth-submit" type="submit" :disabled="submitting">
              <span>{{ submitting ? "处理中" : submitLabel }}</span>
              <ArrowRight :size="18" />
            </button>
          </form>

          <button class="portal-auth-alt" type="button" @click="emit('switch-mode', alternativeMode)">
            {{ modeHint }}
          </button>
        </div>

        <aside class="portal-auth-visual" aria-hidden="true">
          <img :src="authImageSrc" alt="" draggable="false" decoding="async" />
        </aside>
      </section>
    </div>
  </Transition>
</template>
