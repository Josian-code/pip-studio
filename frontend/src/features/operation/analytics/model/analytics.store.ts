import { computed, ref, shallowRef } from "vue";
import { defineStore } from "pinia";
import { analyticsApi } from "../api/analytics.api";
import type { Board, BoardFilter, Filters, Overview, Period } from "../api/analytics.api";
import { failure, isDelta, today } from "../lib/analytics";

const boardDefaults = (): BoardFilter => ({ accountId: "", platformKey: "", days: 30, endDate: today() });

const defaults = (): Filters => ({
  accountId: "",
  endDate: today(),
  period: "total",
  keyword: "",
  sort: "published",
  newOnly: false,
  page: 1,
  size: 20,
});

/** 统计结果只保留当前工作区的一次查询。权限或成员身份变化时清空，不跨空间复用。 */
export const useAnalyticsStore = defineStore("operation.analytics", () => {
  const workspaceId = ref("");
  const filters = ref(defaults());
  const data = shallowRef<Overview | null>(null);
  const board = shallowRef<Board | null>(null);
  const range = ref(boardDefaults());
  const loading = ref(false);
  const error = ref("");
  const scope = ref(0);
  const accounts = computed(() => board.value?.accounts ?? data.value?.accounts ?? []);
  const selected = computed(() =>
    accounts.value.filter((a) => !filters.value.accountId || a.accountId === filters.value.accountId)
  );
  const accountMap = computed(() => new Map(accounts.value.map((a) => [a.accountId, a])));
  const writable = computed(() => (board.value ?? data.value)?.writable === true);
  const delta = computed(() => isDelta(filters.value.period));
  let pending: AbortController | null = null;

  function reset(id = "") {
    pending?.abort();
    pending = null;
    scope.value++;
    workspaceId.value = id;
    data.value = null;
    error.value = "";
    filters.value = defaults();
    range.value = boardDefaults();
    board.value = null;
    loading.value = false;
  }

  async function loadBoard(changes: Partial<BoardFilter> = {}) {
    if (!workspaceId.value) return;
    pending?.abort();
    const request = new AbortController();
    pending = request;
    const next = { ...range.value, ...changes };
    if (!next.endDate || next.endDate > today() || next.endDate < "1990-01-01") next.endDate = today();
    loading.value = true;
    error.value = "";
    try {
      const result = await analyticsApi.board(workspaceId.value, next, request.signal);
      if (pending !== request) return;
      range.value = { ...next, endDate: result.endDate };
      filters.value = { ...defaults(), endDate: result.endDate, accountId: next.accountId };
      board.value = result;
    } catch (err) {
      if (pending !== request) return;
      board.value = null;
      error.value = failure(err);
    } finally {
      if (pending === request) {
        pending = null;
        loading.value = false;
      }
    }
  }

  async function load(changes: Partial<Filters> = {}) {
    if (!workspaceId.value) return;
    pending?.abort();
    const request = new AbortController();
    pending = request;
    const next = { ...filters.value, ...changes };
    if (!isDelta(next.period)) next.newOnly = false;
    if (!next.endDate || next.endDate > today() || next.endDate < "1990-01-01") next.endDate = defaults().endDate;
    loading.value = true;
    error.value = "";
    try {
      const result = await analyticsApi.overview(workspaceId.value, next, request.signal);
      if (pending !== request) return;
      if (next.page > 1 && !result.works.records.length) {
        await load({ ...next, page: Math.max(1, Math.ceil(result.works.totalCount / next.size)) });
        return;
      }
      filters.value = { ...next, endDate: result.endDate };
      data.value = result;
    } catch (err) {
      if (pending !== request) return;
      data.value = null;
      error.value = failure(err);
    } finally {
      if (pending === request) {
        pending = null;
        loading.value = false;
      }
    }
  }

  function filter(changes: Partial<Filters>) {
    return load({ ...changes, page: 1 });
  }
  function period(value: Period) {
    return filter({ period: value });
  }

  return {
    workspaceId,
    board,
    range,
    loadBoard,
    scope,
    filters,
    data,
    loading,
    error,
    accounts,
    selected,
    accountMap,
    writable,
    delta,
    reset,
    load,
    filter,
    period,
  };
});
