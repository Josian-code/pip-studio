<script setup lang="ts">
import { computed, ref, watch } from "vue";

import {
  platformDefaultLogoUrl,
  resolvePlatformLogoUrl,
} from "@/entities/platform/config/platformLogoAssets";

const DEFAULT_PLATFORM_BACKGROUND = "#f2f4f7";
const LIGHT_PLATFORM_LOGO_BACKGROUND = "#252a34";
const PLATFORM_LOGO_SAMPLE_SIZE = 48;
const EDGE_OPAQUE_ALPHA = 160;
const VISIBLE_PIXEL_ALPHA = 32;
const SOLID_EDGE_COVERAGE = 0.62;
const COLORFUL_LOGO_CHROMA = 0.14;
const LIGHT_LOGO_LUMINANCE = 0.78;
const BRAND_BACKGROUND_LIGHT_MIX = 0.84;
const WIDE_PLATFORM_LOGO_RATIO = 1.55;
const platformLogoBackgroundCache = new Map<string, string>();
const platformLogoLayoutCache = new Map<string, "square" | "wide">();
type SampledColorBucket = {
  count: number;
  red: number;
  green: number;
  blue: number;
};

const props = withDefaults(
  defineProps<{
    coverUrl?: string | undefined;
    platformLogoUrl?: string | undefined;
    platformName?: string | undefined;
    title?: string | undefined;
  }>(),
  {
    coverUrl: "",
    platformLogoUrl: "",
    platformName: "",
    title: "",
  }
);

const coverFailed = ref(false);
const platformLogoFailed = ref(false);
const defaultLogoFailed = ref(false);
const platformLogoBackground = ref(DEFAULT_PLATFORM_BACKGROUND);
const platformLogoLayout = ref<"square" | "wide">("square");
const normalizedCoverUrl = computed(() => String(props.coverUrl || "").trim());
const normalizedPlatformLogoUrl = computed(() => resolvePlatformLogoUrl(props.platformLogoUrl));
const fallbackPlatformLogoUrl = computed(() => platformDefaultLogoUrl());
const displayedPlatformLogoUrl = computed(() => {
  if (defaultLogoFailed.value) return "";
  if (platformLogoFailed.value || !normalizedPlatformLogoUrl.value) {
    return fallbackPlatformLogoUrl.value;
  }
  return normalizedPlatformLogoUrl.value;
});
const hasContentCover = computed(() => Boolean(normalizedCoverUrl.value) && !coverFailed.value);
const platformFallbackStyle = computed(() => ({
  backgroundColor: platformLogoBackground.value,
}));

watch(normalizedCoverUrl, () => {
  coverFailed.value = false;
});

watch(normalizedPlatformLogoUrl, () => {
  platformLogoFailed.value = false;
  defaultLogoFailed.value = false;
  platformLogoLayout.value = "square";
});

watch(
  displayedPlatformLogoUrl,
  (logoUrl) => {
    platformLogoBackground.value = platformLogoBackgroundCache.get(logoUrl)
      || DEFAULT_PLATFORM_BACKGROUND;
    platformLogoLayout.value = platformLogoLayoutCache.get(logoUrl) || "square";
  },
  { immediate: true }
);

function handleCoverError() {
  coverFailed.value = true;
}

function handlePlatformLogoLoad(event: Event) {
  const image = event.currentTarget;
  if (!(image instanceof HTMLImageElement)) return;

  const logoUrl = displayedPlatformLogoUrl.value;
  const aspectRatio = image.naturalHeight > 0
    ? image.naturalWidth / image.naturalHeight
    : 1;
  const nextLayout = aspectRatio >= WIDE_PLATFORM_LOGO_RATIO ? "wide" : "square";
  platformLogoLayoutCache.set(logoUrl, nextLayout);
  platformLogoLayout.value = nextLayout;

  const cachedColor = platformLogoBackgroundCache.get(logoUrl);
  if (cachedColor) {
    platformLogoBackground.value = cachedColor;
    return;
  }

  const sampledColor = samplePlatformLogoEdgeColor(image, nextLayout === "wide");
  if (!sampledColor) return;

  platformLogoBackgroundCache.set(logoUrl, sampledColor);
  platformLogoBackground.value = sampledColor;
}

function handlePlatformLogoError() {
  if (displayedPlatformLogoUrl.value === fallbackPlatformLogoUrl.value) {
    defaultLogoFailed.value = true;
    return;
  }
  platformLogoFailed.value = true;
}

function samplePlatformLogoEdgeColor(
  image: HTMLImageElement,
  preferNeutralBackground = false
): string {
  try {
    const canvas = document.createElement("canvas");
    canvas.width = PLATFORM_LOGO_SAMPLE_SIZE;
    canvas.height = PLATFORM_LOGO_SAMPLE_SIZE;

    const context = canvas.getContext("2d", { willReadFrequently: true });
    if (!context) return "";

    context.drawImage(image, 0, 0, PLATFORM_LOGO_SAMPLE_SIZE, PLATFORM_LOGO_SAMPLE_SIZE);
    const pixels = context.getImageData(
      0,
      0,
      PLATFORM_LOGO_SAMPLE_SIZE,
      PLATFORM_LOGO_SAMPLE_SIZE
    ).data;
    const edgeWidth = Math.ceil(PLATFORM_LOGO_SAMPLE_SIZE * 0.16);
    const edgeColorBuckets = new Map<string, SampledColorBucket>();
    const visibleColorBuckets = new Map<string, SampledColorBucket>();
    let edgePixelCount = 0;
    let opaqueEdgePixelCount = 0;
    let visiblePixelWeight = 0;
    let visibleRed = 0;
    let visibleGreen = 0;
    let visibleBlue = 0;

    for (let y = 0; y < PLATFORM_LOGO_SAMPLE_SIZE; y += 1) {
      for (let x = 0; x < PLATFORM_LOGO_SAMPLE_SIZE; x += 1) {
        const offset = (y * PLATFORM_LOGO_SAMPLE_SIZE + x) * 4;
        const alpha = pixels[offset + 3] ?? 0;
        const red = pixels[offset] ?? 0;
        const green = pixels[offset + 1] ?? 0;
        const blue = pixels[offset + 2] ?? 0;

        if (alpha >= VISIBLE_PIXEL_ALPHA) {
          const alphaWeight = alpha / 255;
          visiblePixelWeight += alphaWeight;
          visibleRed += red * alphaWeight;
          visibleGreen += green * alphaWeight;
          visibleBlue += blue * alphaWeight;
          addColorSample(visibleColorBuckets, red, green, blue);
        }

        const isEdge = x < edgeWidth
          || x >= PLATFORM_LOGO_SAMPLE_SIZE - edgeWidth
          || y < edgeWidth
          || y >= PLATFORM_LOGO_SAMPLE_SIZE - edgeWidth;
        if (!isEdge) continue;

        edgePixelCount += 1;
        if (alpha < EDGE_OPAQUE_ALPHA) continue;
        opaqueEdgePixelCount += 1;

        addColorSample(edgeColorBuckets, red, green, blue);
      }
    }

    const opaqueEdgeCoverage = edgePixelCount > 0
      ? opaqueEdgePixelCount / edgePixelCount
      : 0;
    if (opaqueEdgeCoverage < SOLID_EDGE_COVERAGE) {
      if (visiblePixelWeight <= 0) return DEFAULT_PLATFORM_BACKGROUND;

      const dominantVisibleColor = findDominantColor(visibleColorBuckets);
      if (!dominantVisibleColor) return DEFAULT_PLATFORM_BACKGROUND;

      const dominantRed = dominantVisibleColor.red / dominantVisibleColor.count / 255;
      const dominantGreen = dominantVisibleColor.green / dominantVisibleColor.count / 255;
      const dominantBlue = dominantVisibleColor.blue / dominantVisibleColor.count / 255;
      const averageRed = visibleRed / visiblePixelWeight / 255;
      const averageGreen = visibleGreen / visiblePixelWeight / 255;
      const averageBlue = visibleBlue / visiblePixelWeight / 255;
      const luminance = (0.2126 * averageRed)
        + (0.7152 * averageGreen)
        + (0.0722 * averageBlue);
      if (preferNeutralBackground) {
        return luminance >= LIGHT_LOGO_LUMINANCE
          ? LIGHT_PLATFORM_LOGO_BACKGROUND
          : DEFAULT_PLATFORM_BACKGROUND;
      }

      const dominantChroma = Math.max(dominantRed, dominantGreen, dominantBlue)
        - Math.min(dominantRed, dominantGreen, dominantBlue);
      if (dominantChroma >= COLORFUL_LOGO_CHROMA) {
        return sampledColorToTintedBackground(dominantVisibleColor);
      }

      return luminance >= LIGHT_LOGO_LUMINANCE
        ? LIGHT_PLATFORM_LOGO_BACKGROUND
        : DEFAULT_PLATFORM_BACKGROUND;
    }

    const dominantColor = findDominantColor(edgeColorBuckets);
    if (!dominantColor) return "";

    return sampledColorToCss(dominantColor);
  } catch {
    return "";
  }
}

function addColorSample(
  buckets: Map<string, SampledColorBucket>,
  red: number,
  green: number,
  blue: number
) {
  const bucketKey = `${Math.round(red / 24)}-${Math.round(green / 24)}-${Math.round(blue / 24)}`;
  const bucket = buckets.get(bucketKey) || {
    count: 0,
    red: 0,
    green: 0,
    blue: 0,
  };
  bucket.count += 1;
  bucket.red += red;
  bucket.green += green;
  bucket.blue += blue;
  buckets.set(bucketKey, bucket);
}

function findDominantColor(buckets: Map<string, SampledColorBucket>) {
  let dominantColor: SampledColorBucket | undefined;
  for (const bucket of buckets.values()) {
    if (!dominantColor || bucket.count > dominantColor.count) {
      dominantColor = bucket;
    }
  }
  return dominantColor;
}

function sampledColorToCss(color: SampledColorBucket) {
  return `rgb(${Math.round(color.red / color.count)} ${Math.round(
    color.green / color.count
  )} ${Math.round(color.blue / color.count)})`;
}

function sampledColorToTintedBackground(color: SampledColorBucket) {
  const red = color.red / color.count;
  const green = color.green / color.count;
  const blue = color.blue / color.count;
  const mix = BRAND_BACKGROUND_LIGHT_MIX;
  return `rgb(${Math.round(red * (1 - mix) + 255 * mix)} ${Math.round(
    green * (1 - mix) + 255 * mix
  )} ${Math.round(blue * (1 - mix) + 255 * mix)})`;
}
</script>

<template>
  <div
    class="hotspot-cover"
    :class="{ 'is-platform-fallback': !hasContentCover }"
    :style="!hasContentCover ? platformFallbackStyle : undefined"
  >
    <img
      v-if="hasContentCover"
      :src="normalizedCoverUrl"
      :alt="props.title ? `${props.title}封面` : ''"
      loading="lazy"
      referrerpolicy="no-referrer"
      draggable="false"
      @error="handleCoverError"
    />
    <span
      v-else-if="displayedPlatformLogoUrl"
      class="hotspot-cover__platform-logo-stage"
      :class="{ 'is-wide': platformLogoLayout === 'wide' }"
    >
      <img
        class="hotspot-cover__platform-logo"
        :src="displayedPlatformLogoUrl"
        :alt="props.platformName ? `${props.platformName}平台标识` : ''"
        loading="lazy"
        draggable="false"
        @load="handlePlatformLogoLoad"
        @error="handlePlatformLogoError"
      />
    </span>
  </div>
</template>

<style scoped>
.hotspot-cover {
  position: relative;
  isolation: isolate;
}

.hotspot-cover.is-platform-fallback {
  display: grid;
  place-items: center;
  overflow: hidden;
}

.hotspot-cover__platform-logo-stage {
  width: min(56%, 80px);
  max-height: 64%;
  aspect-ratio: 1;
  display: grid;
  flex: 0 0 auto;
  overflow: hidden;
  border-radius: 18%;
}

.hotspot-cover__platform-logo-stage.is-wide {
  width: min(68%, 112px);
  height: auto;
  max-height: 52%;
  aspect-ratio: auto;
  overflow: visible;
  border-radius: 0;
}

.hotspot-cover.is-platform-fallback .hotspot-cover__platform-logo {
  width: 100%;
  height: 100%;
  max-width: none;
  max-height: none;
  display: block;
  border-radius: inherit;
  object-fit: contain;
}

.hotspot-cover.is-platform-fallback
  .hotspot-cover__platform-logo-stage.is-wide
  .hotspot-cover__platform-logo {
  height: auto;
  max-height: 100%;
}
</style>
