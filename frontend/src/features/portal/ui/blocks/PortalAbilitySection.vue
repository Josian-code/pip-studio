<script setup lang="ts">
import { portalAbilityCards } from "../../config/portal-content";
import PortalAbilityCard from "./PortalAbilityCard.vue";

import "../styles/portal-ability.css";
</script>

<template>
  <section class="ability-section" id="abilities" data-nav="light">
    <div class="ability-wrap">
      <header class="ability-head reveal">
        <h2 id="abilityTitle">一念成形，万物可创</h2>
        <p>从定位、选题到创作、发布和复盘，点一张卡就能把需求交给助手。</p>
      </header>
      <div class="ability-rail reveal" id="abilityRail" aria-label="平台能力快捷入口">
        <PortalAbilityCard v-for="card in portalAbilityCards" :key="card.title" :card="card" />
      </div>
      <div class="ability-pager reveal" aria-label="能力分页">
        <button class="ability-page-btn" id="abilityPrev" type="button" aria-label="上一页能力">←</button>
        <span class="ability-page-count" id="abilityPageCount">1 / 2</span>
        <button class="ability-page-btn" id="abilityNext" type="button" aria-label="下一页能力">→</button>
      </div>
    </div>
  </section>
</template>
