<script setup lang="ts">
import type { StyleValue } from "vue";

import type { PortalAbilityCard } from "../../config/portal-content";

defineProps<{
  card: PortalAbilityCard;
}>();

function abilityStyle(asset: string): StyleValue {
  return { "--ability-image": `url('${asset}')` };
}
</script>

<template>
  <article class="ability-card" :class="{ 'is-text-dark': card.textTone === 'dark' }" :style="abilityStyle(card.asset)">
    <div class="card-content">
      <div class="ability-copy">
        <h3>{{ card.title }}</h3>
        <p>{{ card.summary }}</p>
      </div>
      <div class="mini-scene"></div>
      <div class="ability-meta">
        <span>{{ card.displayMeta[0] }}</span>
        <span>{{ card.displayMeta[1] }}</span>
      </div>
    </div>
  </article>
</template>
