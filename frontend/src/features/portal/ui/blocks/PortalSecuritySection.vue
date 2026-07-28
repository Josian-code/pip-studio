<script setup lang="ts">
import { portalSecurityCards } from "../../config/portal-content";

import "../styles/portal-security.css";
</script>

<template>
  <section class="security-section" id="security" data-nav="dark">
    <div class="security-wrap">
      <header class="security-head reveal">
        <h2>授权有界，发布可控</h2>
        <p>账号授权、数据边界、发布确认和审计记录都清楚可见。平台帮你创作，也把控制权留在你手里。</p>
      </header>
      <div class="security-grid reveal">
        <article v-for="card in portalSecurityCards" :key="card.title" class="security-card">
          <figure class="security-card-media">
            <img :src="card.asset" alt="" loading="lazy" decoding="async" />
          </figure>
          <div class="security-card-copy">
            <h3>{{ card.title }}</h3>
            <p>{{ card.text }}</p>
          </div>
        </article>
      </div>
    </div>
  </section>
</template>
