<script setup lang="ts">
import { useRoute } from "vue-router";

import { buildAdminConsoleEntry } from "./admin-entry";

const route = useRoute();
const adminEntry = buildAdminConsoleEntry({
  appBase: import.meta.env.BASE_URL,
  adminDevBase: import.meta.env["VITE_ADMIN_DEV_BASE_PATH"],
  development: import.meta.env.DEV,
  routeFullPath: route.fullPath,
});

window.location.replace(adminEntry);
</script>

<template>
  <main class="grid min-h-dvh place-items-center bg-background text-foreground">
    <p>正在进入 Pip Studio 管理台…</p>
  </main>
</template>
