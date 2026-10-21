<script setup lang="ts">
import { buildPublicAssetUrl } from "@/shared/config";
import { portalFaqs, portalFooterGroups } from "../../config/portal-content";
import type { PortalAuthMode } from "../../model/usePortalAuthRuntime";

import "../styles/portal-finale.css";

const emit = defineEmits<{
  "open-auth": [mode: PortalAuthMode];
}>();

const footerHrefMap: Record<string, string> = {
  平台能力: "#abilities",
  适合谁: "#workbench",
  工具库: "#tools",
  安全: "#security",
};
const ctaArtSrc = buildPublicAssetUrl("assets/images/portal-assets/cta/cta-studio.webp");

function footerHref(label: string): string | undefined {
  return footerHrefMap[label];
}
</script>

<template>
  <section class="finale-section" data-nav="dark">
    <div class="finale-wrap">
      <div class="cta-panel">
        <img class="cta-art" :src="ctaArtSrc" alt="" aria-hidden="true" loading="lazy" decoding="async" />
        <div class="cta-copy">
          <h2>说出第一个想法，让它长成你的&nbsp;IP</h2>
          <p>不用先学工具。先开始，系统会帮你整理方向、生成内容、准备发布。</p>
          <button class="primary-cta" type="button" aria-haspopup="dialog" @click="emit('open-auth', 'login')">
            开始打造我的 IP
          </button>
        </div>
      </div>
      <div class="faq-layout" data-nav="light">
        <div class="faq-title">
          <h2>常见问题</h2>
        </div>
        <div class="faq-list">
          <details v-for="(faq, index) in portalFaqs" :key="faq.question" :open="index === 0">
            <summary>{{ faq.question }}</summary>
            <div class="faq-answer">
              <p v-for="(paragraph, paragraphIndex) in faq.answer" :key="`${faq.question}-${paragraphIndex}`">
                {{ paragraph }}
              </p>
            </div>
          </details>
        </div>
      </div>
      <footer class="footer" data-nav="dark">
        <div>
          <strong>Pip Studio</strong>
          <p>AI 个人 IP 创作运营工作室</p>
        </div>
        <div class="footer-links">
          <div v-for="group in portalFooterGroups" :key="group.title">
            <strong>{{ group.title }}</strong>
            <a v-for="link in group.links" :key="link" :href="footerHref(link)">{{ link }}</a>
          </div>
        </div>
      </footer>
    </div>
  </section>
</template>
