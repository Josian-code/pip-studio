<script setup lang="ts">
import type { StyleValue } from "vue";

import type { PortalHeroCard } from "../../config/portal-content";

defineProps<{
  card: PortalHeroCard;
  index: number;
}>();

const ideaWaveBars = ["24px", "38px", "18px", "48px", "30px", "54px"] as const;
const multimodalWaveBars = ["42px", "21px", "58px", "36px", "48px"] as const;

function sceneStyle(asset: string): StyleValue {
  return { "--scene-image": `url('${asset}')` };
}

function detailStyle(asset: string): StyleValue {
  return { "--detail-image": `url('${asset}')` };
}

function barStyle(height: string): StyleValue {
  return { "--h": height };
}

function getWaveBars(accent: PortalHeroCard["sceneAccent"]): readonly string[] {
  if (accent === "idea-wave") return ideaWaveBars;
  if (accent === "multimodal-wave") return multimodalWaveBars;
  return [];
}
</script>

<template>
  <article
    :class="[
      'hero-card',
      {
        'is-full-card-asset': card.assetMode === 'full-card',
        'has-detail-stage-asset': card.detailAssetMode === 'full-stage',
        'has-luminous-edge': card.edgeTone === 'luminous',
      },
    ]"
    tabindex="0"
    :data-index="index"
  >
    <div class="card-shell">
      <header class="card-head">
        <h2>{{ card.title }}</h2>
        <p>{{ card.summary }}</p>
      </header>
      <div
        :class="[
          'product-scene',
          card.sceneClass,
          'has-asset',
          { 'is-full-card-scene': card.assetMode === 'full-card' },
        ]"
        :style="sceneStyle(card.asset)"
      >
        <div class="scene-grid"></div>
        <div class="ui-panel main"></div>
        <div class="ui-panel side-a"></div>
        <div class="ui-panel side-b"></div>
        <div class="ui-panel bottom"></div>
        <div v-if="card.sceneAccent === 'node-web'" class="node-web">
          <i></i>
          <i></i>
          <i></i>
          <i></i>
        </div>
        <div v-if="getWaveBars(card.sceneAccent).length > 0" class="wave">
          <i v-for="height in getWaveBars(card.sceneAccent)" :key="height" :style="barStyle(height)"></i>
        </div>
        <div class="scene-story" aria-hidden="true">
          <span v-for="story in card.sceneStory" :key="story">{{ story }}</span>
        </div>
      </div>
    </div>
    <div class="detail-layer">
      <div
        v-if="card.detailAssetMode === 'full-stage'"
        class="detail-stage-media"
        :style="detailStyle(card.detailAsset)"
        aria-hidden="true"
      ></div>
      <div class="detail-copy">
        <h3>{{ card.title }}</h3>
        <p>{{ card.summary }}</p>
        <a class="detail-link" :href="card.detailLink">{{ card.detailLinkLabel }}</a>
      </div>
      <div class="detail-board">
        <div v-for="chip in card.detailChips" :key="chip.title" class="detail-chip">
          <strong>{{ chip.title }}</strong>
          <span>{{ chip.text }}</span>
        </div>
      </div>
    </div>
  </article>
</template>
