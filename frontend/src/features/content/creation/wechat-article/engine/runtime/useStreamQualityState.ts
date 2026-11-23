import { computed } from "vue";
import { useWriterWorkbenchHost } from "./writerWorkbenchHost";

import {
  applyQualityPayloadToStream,
  hasStoredQualityScore,
  streamQualityCaption as streamQualityCaptionText,
  streamQualityHasDistribution as hasStreamQualityDistribution,
  streamQualityPercent as streamQualityScorePercent,
  streamScoreKicker as streamScoreKickerText,
  streamScoreTone as streamScoreToneFromValue,
} from "../../lib/streamQuality";
import type { QualityPayload as StreamQualityPayload } from "../../lib/qualityPayload";
import { refValue } from "./streamQualityHelpers";
import type { ArticlePayload, QualityPayload, StreamQualityStateOptions } from "./streamQualityTypes";

export function useStreamQualityState(options: StreamQualityStateOptions = {} as StreamQualityStateOptions) {
  const host = useWriterWorkbenchHost();
  const stream = options.stream;
  const aiTasteMode = options.aiTasteMode;
  const qualityChecking = options.qualityChecking;
  const humanizingDraft = options.humanizingDraft;
  const streamSaving = options.streamSaving;
  const publishingFromStream = options.publishingFromStream;
  const postReduceQualityRefreshing = options.postReduceQualityRefreshing;
  const streamNeedsSync = options.streamNeedsSync;
  const qualityOverlayEnabled = options.qualityOverlayEnabled;

  const streamHasStoredQuality = computed(() => hasStoredQualityScore(stream?.compositeScore));
  const streamQualityStale = computed(() =>
    host ? !host.document.value.quality && streamHasStoredQuality.value
      : Boolean(stream?.articleId && refValue(streamNeedsSync) && streamHasStoredQuality.value)
  );
  const streamHasScore = computed(() => streamHasStoredQuality.value && !streamQualityStale.value);
  const streamScoreTone = computed(() => streamScoreToneFromValue(streamHasScore.value, stream?.compositeScore));
  const streamQualitySections = computed(() => (streamHasScore.value ? stream?.qualitySections || [] : []));
  const streamQualityParagraphs = computed(() => (streamHasScore.value ? stream?.qualityParagraphs || [] : []));
  const streamQualityDistribution = computed(() =>
    streamHasScore.value
      ? stream?.qualityDistribution || { human: 0, suspect: 0, ai: 0 }
      : { human: 0, suspect: 0, ai: 0 }
  );
  const streamQualityHumanizer = computed(() => (streamHasScore.value ? stream?.qualityHumanizer || null : null));
  const streamQualityUsesLlm = computed(() => stream?.qualitySource === "llm_primary");
  const streamQualityModeMatches = computed(() => !stream?.qualityMode || stream.qualityMode === refValue(aiTasteMode));
  const streamQualityPercent = computed(() => streamQualityScorePercent(streamHasScore.value, stream?.compositeScore));
  const streamQualityHasDistribution = computed(() =>
    hasStreamQualityDistribution(streamHasScore.value, streamQualityDistribution.value || {})
  );
  const streamQualityCheckDisabled = computed(
    () =>
      refValue(qualityChecking) ||
      refValue(humanizingDraft) ||
      refValue(streamSaving) ||
      refValue(publishingFromStream) ||
      stream?.active ||
      !String(stream?.markdown || "").trim()
  );
  const streamHumanizeDisabled = computed(
    () =>
      refValue(qualityChecking) ||
      refValue(humanizingDraft) ||
      refValue(streamSaving) ||
      refValue(publishingFromStream) ||
      stream?.active ||
      !String(stream?.markdown || "").trim()
  );
  const streamQualityCaption = computed(() =>
    streamQualityCaptionText({
      failed: stream?.failed,
      hasScore: streamHasScore.value,
      humanizer: streamQualityHumanizer.value,
      markdown: stream?.markdown,
      postReduceRefreshing: refValue(postReduceQualityRefreshing),
      score: stream?.compositeScore,
      stale: streamQualityStale.value,
      usesLlm: streamQualityUsesLlm.value,
      source: stream?.qualitySource,
    })
  );
  const streamScoreKicker = computed(() => streamScoreKickerText(streamHasScore.value, streamQualityUsesLlm.value, stream?.qualitySource));

  function applyQualityPayload(quality: QualityPayload | null = {}, article: ArticlePayload | null = {}) {
    applyQualityPayloadToStream(stream, (quality || {}) as StreamQualityPayload, article || {});
    if (qualityOverlayEnabled) {
      qualityOverlayEnabled.value = false;
    }
  }

  return {
    applyQualityPayload,
    streamHasScore,
    streamHumanizeDisabled,
    streamQualityCaption,
    streamQualityCheckDisabled,
    streamQualityDistribution,
    streamQualityHasDistribution,
    streamQualityHumanizer,
    streamQualityModeMatches,
    streamQualityParagraphs,
    streamQualityPercent,
    streamQualitySections,
    streamQualityStale,
    streamQualityUsesLlm,
    streamScoreKicker,
    streamScoreTone,
  };
}
