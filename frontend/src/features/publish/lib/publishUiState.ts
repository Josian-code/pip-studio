interface CoverPreviewUrlState {
  localCoverPreviewUrl?: string | null | undefined;
  coverCleared?: boolean | undefined;
  coverUrl?: string | null | undefined;
}

interface CoverCropSourceUrlState {
  localCoverCropSourceUrl?: string | null | undefined;
  coverUrl?: string | null | undefined;
  coverPreviewUrl?: string | null | undefined;
}

interface CoverPreviewLabelState {
  localCoverPreviewUrl?: string | null | undefined;
  coverCleared?: boolean | undefined;
  coverUrl?: string | null | undefined;
}

export function buildTitleSelectOptions(
  titleCandidates: unknown[] = [],
  formTitle: string | null | undefined = "",
  articleTitle: string | null | undefined = ""
) {
  const seen = new Set<string>();
  const options: Array<{ label: string; value: string }> = [];
  const pushTitle = (title: unknown) => {
    const value = String(title || "").trim();
    if (!value || seen.has(value)) return;
    seen.add(value);
    options.push({
      label: value,
      value,
    });
  };
  titleCandidates.forEach((title) => pushTitle(title));
  pushTitle(formTitle || articleTitle);
  return options;
}

export function resolveCoverPreviewUrl(state: CoverPreviewUrlState) {
  if (state.localCoverPreviewUrl) return state.localCoverPreviewUrl;
  if (state.coverCleared) return "";
  return state.coverUrl || "";
}

export function resolveCoverCropSourceUrl(state: CoverCropSourceUrlState) {
  return state.localCoverCropSourceUrl || state.coverUrl || state.coverPreviewUrl || "";
}

export function resolveCoverPreviewStateLabel(state: CoverPreviewLabelState) {
  if (state.localCoverPreviewUrl) return "本次上传";
  if (state.coverCleared) return "已清空";
  if (state.coverUrl) return "已保存封面";
  return "尚未设置";
}

export function defaultPublishRequirements() {
  return {
    ready: true,
    blockers: [],
    message: "",
    accountName: "",
    accountId: null,
  };
}
