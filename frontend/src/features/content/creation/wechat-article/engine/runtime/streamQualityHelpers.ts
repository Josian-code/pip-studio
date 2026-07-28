import type { RefLike } from "./streamQualityTypes";

export function refValue<T>(source?: RefLike<T> | null): T | undefined {
  return source?.value;
}

export function isAbortError(error: unknown) {
  return (error as { name?: unknown } | null | undefined)?.name === "AbortError";
}

export function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : String(error || "");
}
