<script setup lang="ts">
import { computed, inject, type Ref } from "vue";
import { useRoute, useRouter } from "vue-router";

import { usePortalAuthRuntime } from "../model/usePortalAuthRuntime";
import { usePortalHomeRuntime } from "../model/usePortalHomeRuntime";
import { useShellStore } from "@/features/shell";
import { logout as logoutSession } from "@/features/user";
import { appMessage } from "@/shared/lib/notification";
import PortalAbilitySection from "./blocks/PortalAbilitySection.vue";
import PortalAuthModal from "./blocks/PortalAuthModal.vue";
import PortalFinaleSection from "./blocks/PortalFinaleSection.vue";
import PortalHeroSection from "./blocks/PortalHeroSection.vue";
import PortalNav from "./blocks/PortalNav.vue";
import PortalPlanSection from "./blocks/PortalPlanSection.vue";
import PortalSecuritySection from "./blocks/PortalSecuritySection.vue";
import PortalToolsSection from "./blocks/PortalToolsSection.vue";
import PortalWorkbenchSection from "./blocks/PortalWorkbenchSection.vue";

import "./PortalHomeView.css";

const { portalRoot } = usePortalHomeRuntime();
const route = useRoute();
const router = useRouter();
const shellStore = useShellStore();
const refreshShellSession = inject<() => Promise<unknown> | unknown>("refreshShellSession", async () => {});
const shellSession = inject<Ref<Record<string, unknown> | null> | null>("shellSession", null);
const portalSession = computed(() => shellSession?.value || null);
const {
  closeAuthModal,
  errors,
  form,
  mode,
  open,
  openAuthModal,
  submitting,
  submitAuth,
  switchAuthMode,
  updateAuthField,
} = usePortalAuthRuntime({
  loginRedirect: () => {
    const redirect = route.query["redirect"];
    const target = Array.isArray(redirect) ? redirect[0] : redirect;
    return typeof target === "string" ? target : undefined;
  },
  refreshShellSession,
  replaceRoute: (target) => router.replace(target),
});

function goDashboard(): void {
  router.push("/dashboard");
}

function goRoute(path: string): void {
  router.push(path);
}

async function logout(): Promise<void> {
  try {
    await logoutSession();
    shellStore.resetSession();
    await router.replace("/");
  } catch (error) {
    const message = error && typeof error === "object" && "message" in error ? String(error.message || "") : "";
    appMessage.error(message || "退出失败");
  }
}
</script>

<template>
  <div ref="portalRoot" class="portal-home">
    <PortalNav
      :session="portalSession"
      @go-dashboard="goDashboard"
      @go-route="goRoute"
      @logout="logout"
      @open-auth="openAuthModal"
    />

    <main class="portal" id="top">
      <PortalHeroSection />
      <PortalAbilitySection />
      <PortalWorkbenchSection />
      <PortalToolsSection />
      <PortalSecuritySection />
      <PortalPlanSection />
      <PortalFinaleSection @open-auth="openAuthModal" />
    </main>

    <PortalAuthModal
      :errors="errors"
      :form="form"
      :mode="mode"
      :open="open"
      :submitting="submitting"
      @close="closeAuthModal"
      @submit="submitAuth"
      @switch-mode="switchAuthMode"
      @update-field="updateAuthField"
    />
  </div>
</template>
