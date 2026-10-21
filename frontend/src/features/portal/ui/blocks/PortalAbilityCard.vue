<script setup lang="ts">
import type { StyleValue } from "vue";

import type { PortalAbilityCard } from "../../config/portal-content";
import { usePortalDeferredAssets } from "../../model/usePortalDeferredAssets";

defineProps<{
  card: PortalAbilityCard;
}>();

const { assetTarget, assetsReady } = usePortalDeferredAssets();

function abilityStyle(asset: string): StyleValue {
  return { "--ability-image": assetsReady.value ? `url('${asset}')` : "none" };
}
</script>

<template>
  <article
    ref="assetTarget"
    class="ability-card"
    :class="{ 'is-text-dark': card.textTone === 'dark' }"
    :style="abilityStyle(card.asset)"
  >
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
