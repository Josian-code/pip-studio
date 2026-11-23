<script setup lang="ts">
import { computed } from "vue";
import type { InspirationSubscriptionItem } from "../../api";
import { socialPostParts, socialQuote } from "../../lib/social-post";
import XQuotePreview from "./XQuotePreview.vue";

defineOptions({ inheritAttrs: false });
const props = defineProps<{ item: InspirationSubscriptionItem; textOnly?: boolean }>();
const quote = computed(() => socialQuote(props.item));
const parts = computed(() => socialPostParts(props.item, quote.value));
</script>

<template>
  <p v-if="parts.length" v-bind="$attrs"><template v-for="(part, i) in parts" :key="i"><a v-if="part.href" :href="part.href" target="_blank"
    rel="noopener noreferrer" class="underline break-words" @click.stop>{{ part.text }}</a><template v-else>{{ part.text }}</template></template></p>
  <slot />
  <XQuotePreview v-if="quote && !textOnly" :key="quote.href" :href="quote.href" :text="quote.text" />
</template>
