const avatars = new Map<string, { value: Promise<string>; expires: number }>();

export function xAvatarHandle(url = "") {
  return /^(?:rsshub:\/\/twitter\/user\/|https?:\/\/(?:www\.)?(?:x|twitter)\.com\/)([a-z0-9_]{1,15})(?:\/status\/\d+)?\/?(?:[?#].*)?$/i.exec(url)?.[1]?.toLowerCase() || "";
}

export function accountAvatar(handle: string) {
  const hit = avatars.get(handle);
  if (hit && hit.expires > Date.now()) return hit.value;
  const value = fetch(`https://api.fxtwitter.com/${handle}`, {
    credentials: "omit", referrerPolicy: "no-referrer", signal: AbortSignal.timeout(6000),
  }).then(async response => {
    if (!response.ok) return "";
    const { user } = await response.json();
    return user?.screen_name?.toLowerCase() === handle && /^https:\/\/pbs\.twimg\.com\//.test(user.avatar_url)
      ? String(user.avatar_url) : "";
  }).catch(() => "");
  const entry = { value, expires: Date.now() + 30 * 60_000 };
  avatars.set(handle, entry);
  if (avatars.size > 256) avatars.delete(avatars.keys().next().value!);
  void value.then(url => { if (!url) entry.expires = Date.now() + 60_000; });
  return value;
}
