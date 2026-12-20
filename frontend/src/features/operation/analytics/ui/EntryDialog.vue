<script setup lang="ts">
import { computed, reactive, ref, watch } from "vue";
import { AppAlert, AppButton, AppInput, AppModal, AppSelect } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import { analyticsApi, type FollowerPoint, type Point, type Post } from "../api/analytics.api";
import { useAnalyticsStore } from "../model/analytics.store";
import { accountOptions, contentTypes, failure, keys, kinds, metrics, today } from "../lib/analytics";

const props = defineProps<{ post?: Post; point?: Point }>();
const emit = defineEmits<{ close: []; saved: [date: string] }>();
const store = useAnalyticsStore();
const scope = store.scope;
const post = props.post;
const point = props.point;
const error = ref("");
const saving = ref(false);
const fansOnly = !post;
const candidates = store.accounts.filter((a) => a.posts > 0);
const accountId = ref(
  post?.accountId ??
    candidates.find((a) => a.accountId === store.filters.accountId)?.accountId ??
    candidates[0]?.accountId ??
    ""
);
const account = computed(() => store.accountMap.get(accountId.value));
const observedOn = ref(point?.date ?? store.filters.endDate);
const category = ref(point?.category ?? "");
const counts = reactive({ views: "", likes: "", comments: "", shares: "", favorites: "", followers: "" });
if (point) for (const key of keys) counts[key] = String(point.values[key] ?? "");
const fans = ref<FollowerPoint>();
const checking = ref(false);
watch(
  [accountId, observedOn],
  async ([id, date], _, onCleanup) => {
    fans.value = undefined;
    counts.followers = "";
    error.value = "";
    checking.value = false;
    if (!fansOnly || !id || !date || date < "1990-01-01" || date > today()) return;
    const request = new AbortController();
    onCleanup(() => request.abort());
    checking.value = true;
    try {
      const point = await analyticsApi.followers(store.workspaceId, id, date, request.signal);
      if (request.signal.aborted || scope !== store.scope) return;
      fans.value = point;
      counts.followers = String(point.followers ?? "");
    } catch (e) {
      if (!request.signal.aborted) error.value = failure(e);
    } finally {
      if (!request.signal.aborted) checking.value = false;
    }
  },
  { immediate: true }
);

function number(raw: string) {
  const value = raw.trim();
  if (!value) return null;
  if (!/^[0-9]{1,12}$/.test(value)) throw new Error("计数请填写最多 12 位非负整数，缺失项留空。");
  return Number(value);
}

async function save() {
  if (saving.value || !account.value || !store.writable || scope !== store.scope) return;
  error.value = "";
  saving.value = true;
  try {
    const only = fansOnly;
    if (only && (!fans.value || checking.value)) return;
    const entry = await analyticsApi.record(store.workspaceId, {
      accountId: accountId.value,
      identityVersion: account.value.identityVersion,
      observedOn: observedOn.value,
      publishAttemptId: post?.postId ?? null,
      publishedOn: post?.publishedOn ?? null,
      title: post?.title ?? null,
      externalId: post?.externalId ?? null,
      originalUrl: null,
      contentType: post?.contentType ?? null,
      category: only ? null : category.value.trim() || null,
      viewKind: post?.viewKind ?? null,
      views: only ? null : number(counts.views),
      likes: only ? null : number(counts.likes),
      comments: only ? null : number(counts.comments),
      shares: only ? null : number(counts.shares),
      favorites: only ? null : number(counts.favorites),
      followers: number(counts.followers),
      expectedSourceId: (only ? fans.value?.sourceId : point?.sourceId) ?? null,
      groupId: null,
    });
    if (scope !== store.scope) return;
    appMessage.success(entry.count ? "已保存运营记录" : "这份数据已登记，无需重复保存");
    emit("saved", observedOn.value);
  } catch (e) {
    error.value = failure(e);
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <AppModal
    open
    size="lg"
    :title="point ? '修订累计数据' : post ? '补录累计数据' : '登记账号粉丝'"
    :description="
      post ? '仅为这条本站发布补数。空白表示未知，真实零值请填 0。' : '粉丝总数属于整个账号，不归因到单条作品。'
    "
    :mask-closable="!saving"
    :closable="!saving"
    @cancel="!saving && emit('close')"
  >
    <form id="analytics-entry" class="grid grid-cols-1 gap-4 sm:grid-cols-2" @submit.prevent="save">
      <div v-if="post" class="space-y-1 rounded-studioMd bg-studio-muted p-3 sm:col-span-2">
        <p class="break-words font-medium">{{ post.title }}</p>
        <p class="break-all text-xs text-studio-secondary">
          {{ post.publishedOn }} 发布 · {{ contentTypes[post.contentType ?? "unknown"] }} · 本站发布编号
          {{ post.postId }}
        </p>
      </div>
      <label class="grid min-w-0 gap-2"
        >平台账号
        <AppSelect
          v-model:value="accountId"
          aria-label="登记账号"
          :options="accountOptions(post ? store.accounts : candidates)"
          :disabled="Boolean(post)"
        />
      </label>
      <label class="grid gap-2"
        >统计日
        <AppInput
          v-model:value="observedOn"
          aria-label="统计日"
          type="date"
          required
          :min="post?.publishedOn ?? '1990-01-01'"
          :max="today()"
          :disabled="Boolean(point)"
        />
      </label>
      <label v-if="post" class="grid gap-2 sm:col-span-2"
        >作品主题<AppInput
          v-model:value="category"
          maxlength="40"
          :placeholder="post.category ? '沿用「' + post.category + '」，填未分类可清除' : '如旅行、测评、创作技巧'"
      /></label>
      <div class="grid grid-cols-2 gap-3 sm:col-span-2 sm:grid-cols-3">
        <template v-if="post">
          <label v-for="key in keys" :key="key" class="grid gap-2"
            >{{ key === "views" ? kinds[post.viewKind] + "次数" : metrics[key] }}
            <AppInput v-model:value="counts[key]" inputmode="numeric" maxlength="12" placeholder="—" />
          </label>
        </template>
        <label v-if="!point" class="grid gap-2"
          >粉丝总数<AppInput
            v-model:value="counts.followers"
            :required="fansOnly"
            :disabled="checking"
            inputmode="numeric"
            maxlength="12"
            placeholder="—"
        /></label>
      </div>
      <p v-if="fansOnly && fans?.sourceId" class="text-xs text-studio-secondary sm:col-span-2">
        这天已登记 {{ fans.followers }} 名粉丝，保存后将修订当天的总数。
      </p>
      <p v-if="point" class="text-xs text-studio-secondary sm:col-span-2">
        修订同日数据时，留空会保留该项原值。可以在登记历史里撤销本次修订。
      </p>
      <AppAlert v-if="error" class="sm:col-span-2" type="error" :message="error" />
    </form>
    <template #footer>
      <AppButton :disabled="saving" @click="emit('close')">取消</AppButton>
      <AppButton
        type="primary"
        html-type="submit"
        form="analytics-entry"
        :loading="saving"
        :disabled="fansOnly && (!fans || checking)"
        >{{ point || fans?.sourceId ? "保存修订" : "保存数据" }}</AppButton
      >
    </template>
  </AppModal>
</template>
