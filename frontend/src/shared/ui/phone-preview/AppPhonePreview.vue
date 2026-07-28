<script setup lang="ts">
type AppPhonePreviewClassValue = string | Record<string, boolean> | Array<string | Record<string, boolean>>;

interface AppPhonePreviewProps {
  ariaLabel?: string | undefined;
  bodyClass?: AppPhonePreviewClassValue | undefined;
  frameTop?: boolean | undefined;
  streaming?: boolean | undefined;
}

withDefaults(defineProps<AppPhonePreviewProps>(), {
  ariaLabel: "手机宽度预览",
  bodyClass: "",
  frameTop: true,
  streaming: false,
});
</script>

<template>
  <div class="app-phone-preview" :class="{ 'is-streaming': streaming }" :aria-label="ariaLabel">
    <div class="app-phone-preview-screen">
      <div v-if="frameTop" class="app-phone-preview-frame-top" aria-hidden="true">
        <span class="app-phone-preview-earpiece"></span>
      </div>
      <div class="app-phone-preview-body" :class="bodyClass">
        <slot />
      </div>
    </div>
  </div>
</template>

<style scoped src="./AppPhonePreview.css"></style>
