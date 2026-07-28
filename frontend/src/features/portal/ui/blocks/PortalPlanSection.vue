<script setup lang="ts">
import { portalPlans } from "../../config/portal-content";

import "../styles/portal-plan.css";
</script>

<template>
  <section class="plan-section" id="plan" data-nav="light">
    <div class="plan-wrap">
      <header class="plan-head reveal">
        <h2>订阅方案和价格</h2>
        <p>产品仍在内测，正式价格会在功能稳定后公布。现在先开放体验入口和升级方向。</p>
      </header>
      <div class="plan-grid reveal">
        <article
          v-for="plan in portalPlans"
          :key="plan.name"
          class="plan-card"
          :class="{ 'is-featured': plan.featured }"
        >
          <div class="plan-card-head">
            <span>{{ plan.badge }}</span>
            <strong>{{ plan.title }}</strong>
          </div>
          <h3>{{ plan.name }}</h3>
          <p>{{ plan.text }}</p>
          <div class="plan-price">
            <strong>{{ plan.price }}</strong>
            <span>{{ plan.priceNote }}</span>
          </div>
          <span class="plan-action">{{ plan.action }}</span>
          <ul>
            <li v-for="point in plan.points" :key="point">{{ point }}</li>
          </ul>
        </article>
      </div>
    </div>
  </section>
</template>
