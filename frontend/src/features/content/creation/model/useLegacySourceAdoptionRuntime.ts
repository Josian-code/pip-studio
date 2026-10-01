import { computed, inject, onBeforeUnmount, ref, shallowRef, unref, watch, type MaybeRef } from "vue";
import { useRoute, useRouter } from "vue-router";
import type { UserSessionPayload } from "@/features/user";
import { getAccountProfileSnapshot, getPlatformAccountIdentity, pagePlatformAccounts } from "@/features/account";
import type { PlatformAccountSummary } from "@/features/account";
import { getLegacyContentSnapshot } from "../api/content-revision.api";
import type { LegacyContentSnapshot } from "../api/content-revision.api";
import { recoverCreativeRequests } from "../api/creative-recovery.api";
import { adoptCreativeLegacySource } from "../api/creative-legacy-source.api";
import type { CreativeLegacySourceAdoptPayload } from "../api/creative-legacy-source.api";
import type { CreationContentType } from "@/entities/content";
import type { CreationMode } from "../api/creative-brief.api";
import { getPublishCapability } from "@/features/publish";
import type { PublishCapabilityDetail, PublishSceneCapability } from "@/features/publish";
import { creativeSceneSelectable } from "./creative-workspace.store";

const MAX_ID = 9223372036854775807n;
const REQUEST_KEY = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
const PAGE_SIZE = 20;

function id(value: unknown): string {
  if (typeof value !== "string" || !/^[1-9]\d{0,18}$/.test(value)) return "";
  return BigInt(value) <= MAX_ID ? value : "";
}

/** 旧稿只作新创作资料的审阅与采用；无来源读取/平台副作用的本地状态不持久化。 */
export function useLegacySourceAdoptionRuntime() {
  const sessionSource = inject<MaybeRef<UserSessionPayload | null> | null>("shellSession", null);
  const session = computed(() => unref(sessionSource));
  const route = useRoute();
  const router = useRouter();
  const queryValue = (key: string) => (route.query as Record<string, unknown>)[key];
  const workspaceId = computed(() => queryValue("workspaceId") === undefined
    ? id(String(session?.value?.activeWorkspaceId ?? "")) : id(queryValue("workspaceId")));
  const itemId = computed(() => id(queryValue("sourceContentItemId")));
  const expectedBodyId = computed(() => queryValue("sourceBodyId") === undefined
    ? "" : id(queryValue("sourceBodyId")));
  const expectedHash = computed(() => typeof queryValue("expectedSourceHash") === "string"
    ? queryValue("expectedSourceHash") as string : "");
  const contentType = computed<CreationContentType>(() => queryValue("contentType") === "image" ? "image" : "article");
  const requestId = computed(() => {
    const value = queryValue("legacySourceRequestId");
    return typeof value === "string" && REQUEST_KEY.test(value) ? value : "";
  });
  const available = computed(() => Boolean(session?.value?.authenticated && workspaceId.value && itemId.value
    && id(String(session.value.activeWorkspaceId ?? "")) === workspaceId.value
    && (queryValue("sourceBodyId") === undefined || expectedBodyId.value)
    && (queryValue("expectedSourceHash") === undefined || /^[a-f0-9]{64}$/.test(expectedHash.value))
    && (queryValue("contentType") === "article" || queryValue("contentType") === "image")
    && (queryValue("legacySourceRequestId") === undefined || requestId.value)));
  const canWrite = computed(() => available.value && Boolean(session?.value?.permissions?.includes("content.write")));
  const source = shallowRef<LegacyContentSnapshot | null>(null);
  const loading = ref(false);
  const busy = ref(false);
  const pending = ref(false);
  const error = ref("");
  const mode = ref<CreationMode>("general");
  const targetType = ref<CreationContentType>(contentType.value);
  const audience = ref("");
  const writingStyle = ref("");
  const notes = ref("");
  const accounts = ref<PlatformAccountSummary[]>([]);
  const accountQuery = ref("");
  const accountPage = ref(1);
  const accountTotal = ref(0);
  const selectedAccount = ref<PlatformAccountSummary | null>(null);
  const identityVersion = ref<number | null>(null);
  const profileVersion = ref<number | null>(null);
  const capability = shallowRef<PublishCapabilityDetail | null>(null);
  const selectedScene = shallowRef<PublishSceneCapability | null>(null);
  const scenePage = ref(1);
  const scenesLoading = ref(false);
  let epoch = 0;
  let accountSearch = 0;
  let sceneSelection = 0;
  let controller = new AbortController();
  // 内部导航只跳过精确同一次写意图；外部改变空间、来源或原键必须重新恢复。
  let pendingScope = "";
  let lastSourceScope = "";
  let lastRequestId = "";
  const sourceScope = () => [workspaceId.value, session?.value?.user?.id ?? "", itemId.value,
    expectedBodyId.value, expectedHash.value, contentType.value].join("|");
  const requestScope = () => `${sourceScope()}|${requestId.value}`;
  const canAdopt = computed(() => canWrite.value && !busy.value && !pending.value && !loading.value
    && Boolean(source.value) && (!expectedHash.value || expectedHash.value === source.value?.sourceHash)
    && (mode.value === "general" || Boolean(selectedAccount.value && selectedScene.value
      && capability.value && creativeSceneSelectable(selectedScene.value, capability.value))));

  function clearAccount() {
    sceneSelection++;
    selectedAccount.value = null;
    identityVersion.value = null;
    profileVersion.value = null;
    capability.value = null;
    selectedScene.value = null;
    scenePage.value = 1;
    scenesLoading.value = false;
  }

  async function loadAccounts(page = 1) {
    if (!available.value || busy.value || pending.value) return;
    const current = epoch;
    const search = ++accountSearch;
    try {
      const result = await pagePlatformAccounts({ workspaceId: workspaceId.value,
        page, size: PAGE_SIZE, query: accountQuery.value }, controller.signal);
      if (current !== epoch || search !== accountSearch || controller.signal.aborted) return;
      accounts.value = result.records;
      accountPage.value = page;
      accountTotal.value = result.totalCount;
    } catch (cause) {
      if (current === epoch && search === accountSearch) error.value = cause instanceof Error ? cause.message : "账号读取失败";
    }
  }

  async function chooseAccount(account: PlatformAccountSummary) {
    if (!available.value || mode.value !== "social" || pending.value) return;
    const current = epoch;
    clearAccount();
    busy.value = true;
    error.value = "";
    try {
      const identity = await getPlatformAccountIdentity({ workspaceId: workspaceId.value, accountId: account.id }, controller.signal);
      const profile = await getAccountProfileSnapshot({ workspaceId: workspaceId.value, accountId: account.id }, controller.signal);
      const directory = await getPublishCapability({ workspaceId: workspaceId.value,
        accountId: account.id, page: 1, size: PAGE_SIZE }, controller.signal);
      if (current !== epoch || controller.signal.aborted || mode.value !== "social") return;
      if (identity.id !== account.id || identity.workspaceId !== workspaceId.value
          || profile.accountId !== account.id || profile.workspaceId !== workspaceId.value
          || profile.identityVersion !== identity.identityVersion || directory.accountId !== account.id
          || directory.workspaceId !== workspaceId.value || directory.identityVersion !== identity.identityVersion
          || directory.platformKey !== identity.platformKey) throw new Error("账号已更新，请重新选择");
      selectedAccount.value = account;
      identityVersion.value = identity.identityVersion;
      profileVersion.value = profile.profileVersion;
      capability.value = directory;
      scenePage.value = 1;
    } catch (cause) {
      if (current === epoch) error.value = cause instanceof Error ? cause.message : "账号读取失败";
    } finally {
      if (current === epoch) busy.value = false;
    }
  }

  async function loadScenes(page = 1) {
    const account = selectedAccount.value;
    if (!available.value || pending.value || !account || scenesLoading.value) return;
    const current = epoch;
    const selection = ++sceneSelection;
    scenesLoading.value = true;
    try {
      const directory = await getPublishCapability({ workspaceId: workspaceId.value,
        accountId: account.id, page, size: PAGE_SIZE }, controller.signal);
      if (current !== epoch || selection !== sceneSelection || controller.signal.aborted
          || selectedAccount.value?.id !== account.id) return;
      if (directory.workspaceId !== workspaceId.value || directory.accountId !== account.id
          || directory.identityVersion !== identityVersion.value || directory.platformKey !== capability.value?.platformKey) {
        clearAccount();
        error.value = "账号或场景已变化，请重新选择账号";
        return;
      }
      capability.value = directory;
      scenePage.value = page;
      if (selectedScene.value && !creativeSceneSelectable(selectedScene.value, directory)) selectedScene.value = null;
    } catch (cause) {
      if (current === epoch && selection === sceneSelection) error.value = cause instanceof Error ? cause.message : "场景读取失败";
    } finally {
      if (current === epoch && selection === sceneSelection) scenesLoading.value = false;
    }
  }

  function chooseScene(scene: PublishSceneCapability) {
    if (mode.value !== "social" || busy.value || pending.value || scenesLoading.value
        || !capability.value?.records.some((candidate) => candidate.sceneKey === scene.sceneKey)
        || !creativeSceneSelectable(scene, capability.value)
        || (scene.contentType !== "article" && scene.contentType !== "image")) return;
    selectedScene.value = scene;
    targetType.value = scene.contentType;
    error.value = "";
  }

  async function openCreation(briefId: string, sourceJobId: string) {
    await router.replace({ path: "/creation", query: { workspaceId: workspaceId.value, briefId, sourceJobId } });
  }

  async function recover() {
    if (!available.value || !requestId.value || busy.value) return;
    const current = epoch;
    const originalScope = requestScope();
    busy.value = true;
    error.value = "";
    try {
      const result = await recoverCreativeRequests({ workspaceId: workspaceId.value,
        legacySourceRequestId: requestId.value }, controller.signal);
      if (current !== epoch || originalScope !== requestScope() || controller.signal.aborted) return;
      if (result.legacySourceBriefId && result.legacySourceJobId) {
        await openCreation(result.legacySourceBriefId, result.legacySourceJobId);
      } else if (result.legacySourceBriefId || result.legacySourceJobId) {
        pending.value = true;
        error.value = "原采用结果不完整，请保留原请求键并联系人工核对。";
      } else {
        pending.value = true;
        error.value = "尚未查到原采用结果。请稍后继续按原请求键核对，不要重复创建。";
      }
    } catch (cause) {
      if (current === epoch) error.value = cause instanceof Error ? cause.message : "原采用结果核对失败";
    } finally {
      if (current === epoch) busy.value = false;
    }
  }

  async function restore() {
    if (pendingScope && requestScope() === pendingScope) return;
    pendingScope = "";
    epoch++;
    controller.abort();
    controller = new AbortController();
    busy.value = false;
    loading.value = false;
    scenesLoading.value = false;
    const current = epoch;
    const currentSourceScope = sourceScope();
    if (currentSourceScope !== lastSourceScope || requestId.value !== lastRequestId) {
      clearAccount();
      lastSourceScope = currentSourceScope;
      lastRequestId = requestId.value;
    }
    source.value = null;
    error.value = "";
    pending.value = Boolean(requestId.value);
    targetType.value = contentType.value;
    if (!available.value) return;
    if (pending.value) {
      await recover();
      return;
    }
    loading.value = true;
    try {
      const result = await getLegacyContentSnapshot({ workspaceId: workspaceId.value,
        contentItemId: itemId.value, ...(expectedBodyId.value ? { contentBodyId: expectedBodyId.value } : {}) },
      controller.signal);
      if (current !== epoch || controller.signal.aborted) return;
      if (result.workspaceId !== workspaceId.value || result.contentItemId !== itemId.value
          || expectedBodyId.value && result.contentBodyId !== expectedBodyId.value) throw new Error("原正文定位已变化");
      source.value = result;
      if (expectedHash.value && expectedHash.value !== result.sourceHash)
        error.value = "原正文已变化，请返回原作品重新选择，不会采用最新正文。";
    } catch (cause) {
      if (current === epoch) error.value = cause instanceof Error ? cause.message : "历史正文读取失败";
    } finally {
      if (current === epoch) loading.value = false;
    }
  }

  async function adopt() {
    const currentSource = source.value;
    if (!canAdopt.value || !currentSource) return;
    const current = epoch;
    const originalSourceScope = sourceScope();
    const account = mode.value === "social" ? selectedAccount.value : null;
    const scene = mode.value === "social" ? selectedScene.value : null;
    const originalDirectory = capability.value;
    const key = crypto.randomUUID();
    let navigationStarted = false;
    const payload: CreativeLegacySourceAdoptPayload = {
      workspaceId: workspaceId.value,
      sourceContentItemId: currentSource.contentItemId,
      sourceBodyId: currentSource.contentBodyId,
      expectedSourceHash: currentSource.sourceHash,
      creationMode: mode.value,
      accountId: account?.id ?? null,
      sceneKey: scene?.sceneKey ?? null,
      expectedIdentityVersion: mode.value === "social" ? identityVersion.value : null,
      expectedProfileVersion: mode.value === "social" ? profileVersion.value : null,
      contentType: scene?.contentType === "image" ? "image" : scene?.contentType === "article" ? "article" : targetType.value,
      presentationSubtype: scene?.presentationSubtype ?? null,
      requirements: { audience: audience.value || null, writingStyle: writingStyle.value || null, notes: notes.value || null },
      requestId: key,
    };
    busy.value = true;
    error.value = "";
    try {
      if (account && scene) {
        const refreshed = await getPublishCapability({ workspaceId: workspaceId.value,
          accountId: account.id, sceneKey: scene.sceneKey, page: 1, size: 1 }, controller.signal);
        if (current !== epoch || originalSourceScope !== sourceScope()) return;
        const selected = refreshed.records.find((candidate) => candidate.sceneKey === scene.sceneKey);
        if (refreshed.workspaceId !== workspaceId.value || refreshed.accountId !== account.id
            || refreshed.identityVersion !== identityVersion.value || refreshed.platformKey !== originalDirectory?.platformKey
            || identityVersion.value !== payload.expectedIdentityVersion
            || profileVersion.value !== payload.expectedProfileVersion
            || !selected || selected.sceneVersion !== scene.sceneVersion || selected.ruleHash !== scene.ruleHash
            || selected.contentType !== scene.contentType || selected.presentationSubtype !== scene.presentationSubtype
            || !creativeSceneSelectable(selected, refreshed) || mode.value !== "social"
            || selectedAccount.value?.id !== account.id || selectedScene.value?.sceneKey !== scene.sceneKey) {
          selectedScene.value = null;
          throw new Error("账号场景已变化，请重新选择");
        }
      }
      if (current !== epoch || originalSourceScope !== sourceScope()) return;
      pending.value = true;
      pendingScope = [workspaceId.value, session?.value?.user?.id ?? "", currentSource.contentItemId,
        currentSource.contentBodyId, currentSource.sourceHash, payload.contentType, key].join("|");
      navigationStarted = true;
      await router.replace({ path: "/creation/legacy-source", query: { workspaceId: workspaceId.value,
        sourceContentItemId: currentSource.contentItemId, sourceBodyId: currentSource.contentBodyId,
        expectedSourceHash: currentSource.sourceHash, contentType: payload.contentType,
        legacySourceRequestId: key } });
      if (current !== epoch) return;
      if (requestScope() !== pendingScope || requestId.value !== key) throw new Error("原请求键未能保存，尚未提交采用");
      const result = await adoptCreativeLegacySource(payload);
      if (current !== epoch) return;
      pendingScope = "";
      await openCreation(result.brief.briefId, result.sourceResolution.jobId);
    } catch (cause) {
      if (current === epoch) {
        if (requestId.value !== key) {
          pending.value = false;
          pendingScope = "";
          error.value = navigationStarted ? "原请求键未能保存，尚未提交采用；请检查页面后重试。"
            : cause instanceof Error ? cause.message : "账号场景核对失败";
        } else error.value = cause instanceof Error ? cause.message : "采用结果待核对，请按原请求键查询";
      }
    } finally {
      if (current === epoch) busy.value = false;
    }
  }

  watch(mode, () => { clearAccount(); }, { flush: "sync" });
  watch(
    () => [
      route.query,
      queryValue("workspaceId"), queryValue("sourceContentItemId"), queryValue("sourceBodyId"),
      queryValue("expectedSourceHash"), queryValue("contentType"), queryValue("legacySourceRequestId"),
      session?.value?.activeWorkspaceId, session?.value?.user?.id, session?.value?.authenticated,
    ] as const,
    () => { void restore(); },
    { immediate: true, flush: "sync" },
  );
  onBeforeUnmount(() => { epoch++; controller.abort(); });
  return { workspaceId, available, canWrite, source, loading, busy, pending, error, mode, targetType,
    audience, writingStyle, notes, accounts, accountQuery, accountPage, accountTotal, selectedAccount,
    capability, selectedScene, scenePage, scenesLoading, canAdopt,
    loadAccounts, chooseAccount, loadScenes, chooseScene, restore, recover, adopt };
}
