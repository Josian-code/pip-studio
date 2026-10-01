type PackageRequestHashInput = {
  requestType: "prepare" | "reprepare";
  workspaceId: string;
  planTargetId: string;
  expectedTargetVersion: string;
  expectedCurrentVersionId?: string | null;
  payloadJson: string;
};

function canonicalize(value: unknown): unknown {
  if (Array.isArray(value)) return value.map((item) => canonicalize(item));
  if (value && typeof value === "object") {
    return Object.fromEntries(
      Object.entries(value as Record<string, unknown>)
        .sort(([left], [right]) => left < right ? -1 : left > right ? 1 : 0)
        .map(([key, item]) => [key, canonicalize(item)])
    );
  }
  return value;
}

function bytesToHex(bytes: Uint8Array): string {
  return Array.from(bytes, (value) => value.toString(16).padStart(2, "0")).join("");
}

/** 与后端 PublishPackagePreparationService 使用相同字段顺序和规范化规则计算请求摘要。 */
export async function packageRequestHash(input: PackageRequestHashInput): Promise<string> {
  let payload: unknown;
  try {
    payload = JSON.parse(input.payloadJson);
  } catch {
    throw new Error("平台载荷不是合法 JSON，无法生成请求摘要。");
  }
  const identity = {
    schemaVersion: 1,
    requestType: input.requestType,
    workspaceId: String(input.workspaceId),
    planTargetId: String(input.planTargetId),
    expectedTargetVersion: String(input.expectedTargetVersion),
    expectedCurrentVersionId: input.expectedCurrentVersionId == null
      ? null : String(input.expectedCurrentVersionId),
    payload: canonicalize(payload),
  };
  const serialized = JSON.stringify(identity);
  const digest = await globalThis.crypto.subtle.digest(
    "SHA-256",
    new TextEncoder().encode(serialized)
  );
  return bytesToHex(new Uint8Array(digest));
}
