async function requestPost(handle: string, id: string) {
  const response = await fetch(`https://api.fxtwitter.com/${handle}/status/${id}`, {
    credentials: "omit", referrerPolicy: "no-referrer", signal: AbortSignal.timeout(12000),
  });
  if (!response.ok) return;
  const { tweet } = await response.json();
  if (tweet?.id !== id) return;
  return tweet;
}

// Public preview metadata only; component recycling must not restart a shared request.
const previews = new Map<string, { result: ReturnType<typeof requestPost>; expires: number }>();
export function fetchQuotePreview(handle: string, id: string) {
  const hit = previews.get(id);
  if (hit && hit.expires > Date.now()) return hit.result;
  const result = requestPost(handle, id);
  previews.set(id, { result, expires: Date.now() + 5 * 60_000 });
  if (previews.size > 64) previews.delete(previews.keys().next().value!);
  function discard() {
    if (previews.get(id)?.result === result) previews.delete(id);
  }
  void result.then(tweet => { if (!tweet) discard(); }, discard);
  return result;
}
