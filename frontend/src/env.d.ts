declare module "*.vue" {
  import type { DefineComponent } from "vue";

  interface VueModuleProps {
    [key: string]: unknown;
  }

  interface VueModuleBindings {
    [key: string]: unknown;
  }

  const component: DefineComponent<VueModuleProps, VueModuleBindings, unknown>;
  export default component;
}
