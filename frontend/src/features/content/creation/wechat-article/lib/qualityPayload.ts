export type QualityPayload = {
  compositeScore?: unknown | undefined;
  scoreSource?: unknown | undefined;
  detectionSource?: unknown | undefined;
  llmDetection?:
    | {
        diagnosisSource?: unknown | undefined;
        mode?: unknown | undefined;
      }
    | null
    | undefined;
  rewriteReport?:
    | {
        detectionMode?: unknown | undefined;
        diagnosisPipeline?:
          | {
              mode?: unknown | undefined;
            }
          | undefined;
      }
    | null
    | undefined;
};

export function qualityPayloadHasScore(quality?: QualityPayload | null): boolean {
  const raw = quality?.compositeScore;
  if (raw === null || raw === undefined) return false;
  if (typeof raw === "string" && !raw.trim()) return false;
  return Number.isFinite(Number(raw));
}

export function qualityPayloadUsesLlm(quality?: QualityPayload | null): boolean {
  return (
    quality?.scoreSource === "llm_primary" ||
    quality?.detectionSource === "llm_primary" ||
    quality?.llmDetection?.diagnosisSource === "llm_primary"
  );
}

export function qualityPayloadMode(quality: QualityPayload = {}): string {
  return String(
    quality?.rewriteReport?.detectionMode ||
      quality?.rewriteReport?.diagnosisPipeline?.mode ||
      quality?.llmDetection?.mode ||
      ""
  )
    .trim()
    .toLowerCase();
}
