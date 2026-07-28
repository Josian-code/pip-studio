import type { Ref } from "vue";

import type { PreviewToolbarLinkRequest } from "./usePreviewToolbarRuntime";

type PreviewLinkRuntimeOptions = {
  href: Ref<string>;
  open: Ref<boolean>;
  defaultHref?: string | undefined;
};

export function usePreviewLinkRuntime(options: PreviewLinkRuntimeOptions) {
  const defaultHref = options.defaultHref || "https://";
  let pendingSubmit: PreviewToolbarLinkRequest["submit"] | null = null;

  function closeLinkDialog() {
    options.open.value = false;
    options.href.value = defaultHref;
    pendingSubmit = null;
  }

  function requestLinkHref(request: PreviewToolbarLinkRequest) {
    pendingSubmit = request.submit;
    options.href.value = request.initialHref || defaultHref;
    options.open.value = true;
    return true;
  }

  function submitLinkHref() {
    const submit = pendingSubmit;
    if (submit) {
      submit(options.href.value);
    }
    closeLinkDialog();
    return true;
  }

  return {
    closeLinkDialog,
    requestLinkHref,
    submitLinkHref,
  };
}
