// @vitest-environment jsdom
import { createApp, defineComponent, h, nextTick, reactive, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { CreativeBriefPreviewPayload } from "@/features/content/creation";
import type { SubscriptionExpansionSnapshot } from "../../api/subscription-expansion.api";
import { useSubscriptionExpansionRuntime } from "./useSubscriptionExpansionRuntime";

const mocks = vi.hoisted(() => ({
  route: { query: {} as Record<string, string> }, replace: vi.fn(), prepare: vi.fn(),
  prepareHotspot: vi.fn(), start: vi.fn(), recover: vi.fn(), identity: vi.fn(), profile: vi.fn(),
  beforePrepare: vi.fn(),
}));
vi.mock("vue-router", () => ({ useRoute: () => mocks.route, useRouter: () => ({ replace: mocks.replace }) }));
vi.mock("@/features/account", () => ({ getPlatformAccountIdentity: mocks.identity, getAccountProfileSnapshot: mocks.profile }));
vi.mock("../../api/subscription-expansion.api", () => ({
  prepareSubscriptionExpansion: mocks.prepare, startSubscriptionExpansion: mocks.start, recoverSubscriptionExpansion: mocks.recover,
}));
vi.mock("../../api/hotspot-managed-expansion.api", () => ({
  prepareHotspotManagedExpansion: mocks.prepareHotspot, startHotspotManagedExpansion: mocks.start,
  recoverHotspotManagedExpansion: mocks.recover,
}));

describe("creation factors in managed inspiration expansion", () => {
  let app: ReturnType<typeof createApp>;
  let host: HTMLDivElement;
  let runtime: ReturnType<typeof useSubscriptionExpansionRuntime>;
  const creationContext = ref<CreativeBriefPreviewPayload | null>(null);
  const sourceId = ref("21");
  const snapshot: SubscriptionExpansionSnapshot = {
    sessionId: "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", commandId: "31", jobId: null, status: "prepared",
    scopeHash: "hash", maximumQuotaUnits: "10", expiresAt: "2026-10-23T00:00:00Z", sourceScope: "summary",
    sourceIncomplete: true, errorCode: "", channelItemId: "21", sourceTitle: "跑步新闻", creationMode: "social",
    accountId: "7", contentType: "article", userRequirements: "具体例子", candidates: [],
  };

  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
    mocks.route.query = reactive({});
    mocks.replace.mockResolvedValue(undefined);
    mocks.beforePrepare.mockResolvedValue(true);
    mocks.prepare.mockImplementation(async () => originalSnapshot());
    mocks.prepareHotspot.mockImplementation(async () => ({ ...originalSnapshot(), hotspotItemId: "21" }));
    sourceId.value = "21";
    creationContext.value = {
      workspaceId: "11", expectedIdentityVersion: 2, expectedProfileVersion: 3,
      input: { entry: "creation", creationMode: "social", creationMethod: "inspiration", accountId: "7",
        contentType: "article", intent: "面向新手介绍跑步", sources: [], factDecisions: [],
        requirements: { domain: "健康", audience: "新手", writingStyle: "" } },
    };
    host = document.createElement("div");
  });
  afterEach(() => { app?.unmount(); host.remove(); });

  function mount(sourceKind: "subscription" | "hotspot" = "subscription") {
    app = createApp(defineComponent({ setup() {
      runtime = useSubscriptionExpansionRuntime({
        sourceKind, workspaceId: ref("11"), identity: ref("user-9"), authenticated: ref(true), writable: ref(true),
        sourceId, creationMode: ref("social"), accountId: ref("7"), contentType: ref("article"),
        userRequirements: ref("具体例子"), creationContext, beforePrepare: mocks.beforePrepare, onRestoreSource: vi.fn(),
      });
      return () => h("div");
    } }));
    app.mount(host);
  }

  function originalSnapshot(): SubscriptionExpansionSnapshot {
    return { ...snapshot, creationContext: JSON.parse(JSON.stringify({
      input: creationContext.value!.input,
      expectedIdentityVersion: creationContext.value!.expectedIdentityVersion,
      expectedProfileVersion: creationContext.value!.expectedProfileVersion,
    })) };
  }

  async function flush() {
    await Promise.resolve();
    await nextTick();
    await Promise.resolve();
  }

  it.each(["subscription", "hotspot"] as const)("%s uses the visible profile version and all temporary factors without starting a paid job", async (source) => {
    mount(source);
    await runtime.prepare();
    const prepare = source === "hotspot" ? mocks.prepareHotspot : mocks.prepare;
    const payload = prepare.mock.calls[0]![0];
    expect(payload).toMatchObject({ accountId: "7", expectedIdentityVersion: 2, expectedProfileVersion: 3,
      userRequirements: "具体例子", creationInput: creationContext.value!.input });
    expect(payload.creationInput).not.toBe(creationContext.value!.input);
    expect(mocks.identity).not.toHaveBeenCalled();
    expect(mocks.profile).not.toHaveBeenCalled();
    expect(mocks.start).not.toHaveBeenCalled();
    expect(runtime.contextChanged.value).toBe(false);
    creationContext.value!.input.requirements!.audience = "退休人群";
    expect(payload.creationInput.requirements.audience).toBe("新手");
    expect(runtime.contextChanged.value).toBe(true);
    expect(prepare).toHaveBeenCalledTimes(1);
  });

  it("does not silently reload an unseen profile when the creation page has no current snapshot", async () => {
    creationContext.value = null;
    mount();
    await runtime.prepare();
    expect(runtime.error.value).toContain("账号画像");
    expect(mocks.prepare).not.toHaveBeenCalled();
    expect(mocks.profile).not.toHaveBeenCalled();
  });

  it.each(["subscription", "hotspot"] as const)("%s saves the current Brief before composing its recovery URL", async (source) => {
    let saved!: (value: boolean) => void;
    mocks.beforePrepare.mockImplementation(() => new Promise<boolean>((resolve) => { saved = resolve; }));
    mount(source);
    const preparing = runtime.prepare();
    await runtime.prepare();
    expect(mocks.beforePrepare).toHaveBeenCalledTimes(1);
    expect(mocks.replace).not.toHaveBeenCalled();
    expect(mocks.prepare).not.toHaveBeenCalled();
    expect(mocks.prepareHotspot).not.toHaveBeenCalled();
    mocks.route.query["briefId"] = "55";
    creationContext.value!.input.intent = "保存后的创作目标";
    saved(true);
    await preparing;
    expect(mocks.replace).toHaveBeenCalledWith({ query: expect.objectContaining({ briefId: "55" }) });
    const prepare = source === "hotspot" ? mocks.prepareHotspot : mocks.prepare;
    expect(prepare.mock.calls[0]![0].creationInput.intent).toBe("保存后的创作目标");
    expect(runtime.contextChanged.value).toBe(false);
    expect(mocks.start).not.toHaveBeenCalled();
  });

  it("does not create a request when saving the Brief is unsuccessful or unknown", async () => {
    mocks.beforePrepare.mockResolvedValue(false);
    mount();
    await runtime.prepare();
    expect(mocks.replace).not.toHaveBeenCalled();
    expect(mocks.prepare).not.toHaveBeenCalled();
    expect(runtime.busy.value).toBe(false);
    expect(sessionStorage.length).toBe(0);
  });

  it.each(["subscription", "hotspot"] as const)("%s restores the original conditions across refresh and detects only real changes", async (source) => {
    const original = originalSnapshot();
    original.creationContext!.input = {
      ...original.creationContext!.input, presentationSubtype: null, sceneKey: null,
      requirements: { writingStyle: "", audience: "新手", domain: "健康", notes: null },
    };
    if (source === "hotspot") original.hotspotItemId = "21";
    const prefix = source === "hotspot" ? "hotspotManagedExpansion" : "subscriptionExpansion";
    mocks.route.query = reactive({ [`${prefix}RequestId`]: original.sessionId, [`${prefix}ItemId`]: "21",
      [`${prefix}WorkspaceId`]: "11", briefId: "55" });
    mocks.recover.mockResolvedValue(original);
    const currentContext = creationContext.value;
    creationContext.value = null;
    mount(source);
    await flush();
    expect(runtime.snapshot.value).toEqual(original);
    expect(runtime.contextChanged.value).toBe(false);
    expect(runtime.contextUnavailable.value).toBe(false);
    creationContext.value = currentContext;
    expect(runtime.contextChanged.value).toBe(false);
    creationContext.value!.input.requirements!.writingStyle = null;
    expect(runtime.contextChanged.value).toBe(true);
    creationContext.value!.input.requirements!.writingStyle = "";
    expect(runtime.contextChanged.value).toBe(false);
    creationContext.value!.expectedProfileVersion = 4;
    expect(runtime.contextChanged.value).toBe(true);
    expect(mocks.prepare).not.toHaveBeenCalled();
    expect(mocks.prepareHotspot).not.toHaveBeenCalled();
    expect(mocks.start).not.toHaveBeenCalled();
  });

  it("keeps missing historical conditions distinct from changed conditions", async () => {
    mocks.route.query = reactive({ subscriptionExpansionRequestId: snapshot.sessionId,
      subscriptionExpansionItemId: "21", subscriptionExpansionWorkspaceId: "11" });
    mocks.recover.mockResolvedValue(snapshot);
    mount();
    await flush();
    expect(runtime.contextUnavailable.value).toBe(true);
    expect(runtime.contextChanged.value).toBe(false);
  });
});
