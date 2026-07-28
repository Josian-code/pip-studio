import type { PublishConfirmationResponse } from "../types";

export type PublishPayload = PublishConfirmationResponse;

export interface PublishHydrationOptions {
  preserveForm?: boolean | undefined;
  preserveTitleCandidates?: boolean | undefined;
}

interface PublishHydrationCurrentState {
  titleCandidates?: unknown[] | undefined;
}

interface PublishCoverPayloadSnapshot {
  coverUrl: string;
  coverImagePath: string;
}

export function buildPublishHydrationState(
  data: PublishPayload,
  options: PublishHydrationOptions = {},
  currentState: PublishHydrationCurrentState = {}
) {
  const nextArticle = data.article || {};
  return {
    coverCleared: false,
    form: options.preserveForm
      ? null
      : {
          summary: nextArticle.summary || "",
          title: nextArticle.title || "",
        },
    payload: data,
    titleCandidateError: "",
    titleCandidates: options.preserveTitleCandidates
      ? currentState.titleCandidates || []
      : Array.isArray(data.titleCandidates)
        ? data.titleCandidates
        : [],
  };
}

export function snapshotPublishCoverPayload(payload?: PublishPayload | null): PublishCoverPayloadSnapshot | null {
  return payload
    ? {
        coverImagePath: payload.article?.coverImagePath || "",
        coverUrl: payload.coverUrl || "",
      }
    : null;
}

export function clearPersistedPublishCoverPayload(payload?: PublishPayload | null) {
  if (!payload) return;
  payload.coverUrl = "";
  if (payload.article) {
    payload.article.coverImagePath = "";
  }
}

export function restorePublishCoverPayload(
  payload?: PublishPayload | null | undefined,
  snapshot?: PublishCoverPayloadSnapshot | null
) {
  if (!payload || !snapshot) return;
  payload.coverUrl = snapshot.coverUrl;
  if (payload.article) {
    payload.article.coverImagePath = snapshot.coverImagePath;
  }
}
