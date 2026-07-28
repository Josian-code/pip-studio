export interface PublishSuggestionResult {
  summary?: unknown | undefined;
  titleCandidates?: unknown | undefined;
}

interface PublishSuggestionApplyInput {
  result?: PublishSuggestionResult | null | undefined;
  manual?: boolean | undefined;
  currentTitle?: string | undefined;
  currentSummary?: string | undefined;
  titleBeforeRequest?: string | undefined;
  summaryBeforeRequest?: string | undefined;
}

interface TitleCandidateApplyInput {
  result?: PublishSuggestionResult | null | undefined;
  manual?: boolean | undefined;
}

export function normalizePublishTitleCandidates(value: unknown) {
  return Array.isArray(value) ? value : [];
}

export function normalizePublishSummary(value: unknown) {
  return String(value || "").trim();
}

export function applyPublishSuggestionsState(input: PublishSuggestionApplyInput) {
  const titleCandidates = normalizePublishTitleCandidates(input.result?.titleCandidates);
  const summary = normalizePublishSummary(input.result?.summary);
  const manual = Boolean(input.manual);
  const hasTitleCandidate = Boolean(titleCandidates[0]);
  const shouldApplyTitle =
    hasTitleCandidate && (manual || String(input.currentTitle || "") === String(input.titleBeforeRequest || ""));
  const shouldApplySummary =
    Boolean(summary) && (manual || String(input.currentSummary || "") === String(input.summaryBeforeRequest || ""));

  return {
    nextSummary: shouldApplySummary ? summary : "",
    nextTitle: shouldApplyTitle ? String(titleCandidates[0] || "") : "",
    shouldApplySummary,
    shouldApplyTitle,
    titleCandidates,
  };
}

export function applyTitleCandidatesState(input: TitleCandidateApplyInput) {
  const titleCandidates = normalizePublishTitleCandidates(input.result?.titleCandidates);
  const shouldApplyTitle = Boolean(input.manual && titleCandidates[0]);

  return {
    nextTitle: shouldApplyTitle ? String(titleCandidates[0] || "") : "",
    shouldApplyTitle,
    titleCandidates,
  };
}
