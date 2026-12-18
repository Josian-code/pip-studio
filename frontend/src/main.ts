import { createApp } from "vue";
import "@fontsource/geist/400.css";
import "@fontsource/geist/500.css";
import "@fontsource/geist/600.css";
import "@fontsource/geist/700.css";

import App from "@/App.vue";
import { setupRouter, setupStore } from "@/app/providers";
import "@/app/styles/index.css";

const app = createApp(App);

setupStore(app);
const router = setupRouter(app);
void router.isReady().then(() => {
  app.mount("#app");
  document.documentElement.classList.remove("portal-starting");
});
