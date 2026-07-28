import type { PreviewEditorToolbarActionName, PreviewEditorToolbarActions } from "../../../types";
import { previewHighlightPresets, previewTextColorPresets } from "./presets";

export const previewEditorBlockOptions = [
  { label: "正文", value: "paragraph" },
  { label: "大标题", value: "h2" },
  { label: "中标题", value: "h3" },
  { label: "小标题", value: "h4" },
];

type PreviewToolbarUiProps = {
  actions?: PreviewEditorToolbarActions | undefined;
};

type PreviewToolbarEmit = (
  name: "update:customHighlightColor" | "update:customQuoteBgColor" | "update:customTextColor",
  value: string
) => void;

function getEventTargetValue(event: Event | null | undefined): string {
  return String((event?.target as HTMLInputElement | null)?.value || "");
}

export function usePreviewEditorToolbarUi(props: PreviewToolbarUiProps, emit: PreviewToolbarEmit) {
  function invoke(name: PreviewEditorToolbarActionName, ...args: unknown[]) {
    return props.actions?.[name]?.(...args);
  }

  function updateCustomTextColor(event: Event) {
    const value = getEventTargetValue(event);
    emit("update:customTextColor", value);
    invoke("applyTextColor", value);
  }

  function updateCustomHighlightColor(event: Event) {
    const value = getEventTargetValue(event);
    emit("update:customHighlightColor", value);
    invoke("applyHighlightColor", value);
  }

  function updateCustomQuoteBgColor(event: Event) {
    const value = getEventTargetValue(event);
    emit("update:customQuoteBgColor", value);
    invoke("applyQuoteBackground", value);
  }

  return {
    blockOptions: previewEditorBlockOptions,
    highlightPresets: previewHighlightPresets,
    invoke,
    textColorPresets: previewTextColorPresets,
    updateCustomHighlightColor,
    updateCustomQuoteBgColor,
    updateCustomTextColor,
  };
}
