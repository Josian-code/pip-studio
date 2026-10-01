/** 与execution内联材料大小上限一致，下载错误JSON不能被当作原清单。 */
const MAX_HANDOFF_BYTES = 2_000_000;

/** 校验原下载字节，不能解析后重新编码导致bigint或字段格式变化。 */
export async function requireHandoffArtifactBytes(blob: Blob, expectedHash: string): Promise<void> {
  if (blob.type !== "application/json" || blob.size <= 0 || blob.size > MAX_HANDOFF_BYTES
      || !/^[a-f0-9]{64}$/.test(expectedHash) || !globalThis.crypto?.subtle) {
    throw new Error("交接清单无法校验，请重新读取原材料。");
  }
  const hash = await crypto.subtle.digest("SHA-256", await blob.arrayBuffer());
  const actual = Array.from(new Uint8Array(hash), (byte) => byte.toString(16).padStart(2, "0")).join("");
  if (actual !== expectedHash) throw new Error("交接清单与原产物不一致，请重新读取。");
}
