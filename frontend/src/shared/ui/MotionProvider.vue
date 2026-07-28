<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from "vue";
import { gsap } from "gsap";

const rootRef = ref<HTMLDivElement | null>(null);
let ctx: ReturnType<typeof gsap.context> | null = null;

function motionAllowed() {
  return !window.matchMedia?.("(prefers-reduced-motion: reduce)")?.matches;
}

onMounted(() => {
  const root = rootRef.value;
  if (!root || !motionAllowed()) return;
  ctx = gsap.context(() => {
    const contentChildren = root.querySelectorAll(".studio-content > *");

    if (contentChildren.length) {
      gsap.fromTo(
        contentChildren,
        { autoAlpha: 0.86, y: 10 },
        { autoAlpha: 1, y: 0, duration: 0.55, ease: "power2.out", stagger: 0.035 }
      );
    }
  }, root);
});

onBeforeUnmount(() => {
  ctx?.revert();
});
</script>

<template>
  <div ref="rootRef" class="motion-provider">
    <slot></slot>
  </div>
</template>
