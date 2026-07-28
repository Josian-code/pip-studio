<script setup lang="ts">
import { portalHeroCards } from "../../config/portal-content";
import PortalHeroCard from "./PortalHeroCard.vue";

import "../styles/portal-hero.css";
</script>

<template>
  <section class="hero" id="hero" data-nav="dark">
    <div class="hero-sticky">
      <div class="hero-copy" id="heroCopy">
        <h1>Pip Studio</h1>
        <p class="hero-kicker">AI 个人 IP 创作运营工作室</p>
      </div>

      <div class="hero-stage" id="heroStage">
        <div class="hero-cards" id="heroCards" aria-label="内容身份卡片舞台">
          <PortalHeroCard v-for="(card, index) in portalHeroCards" :key="card.title" :card="card" :index="index" />
        </div>
      </div>
      <p class="hero-slogan" id="heroSlogan">让藏在人群里的光，被世界看见</p>
    </div>
  </section>
</template>
