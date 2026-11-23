<script setup lang="ts">
import { computed } from "vue";
import { AppAutoComplete, AppFormItem, AppInput, AppSelect, AppSwitch, AppTextarea } from "@/shared/ui";
import type { AccountMediaPreferences, AccountProfile } from "../api";
import { ACCOUNT_MEDIA_PREFERENCE_MODULES } from "../config/account-profile.constant";
import { articleWritingValue, isLegacyLengthPreset } from "../lib/articleWriting";
import { composeNotesWithTailConfig, parseTailConfigFromNotes } from "../lib/accountTail";
import ArticleWritingEditor from "./ArticleWritingEditor.vue";
import AccountFieldLabel from "./AccountFieldLabel.vue";

const props = defineProps<{ profile: AccountProfile; media: AccountMediaPreferences; contentType: string; platformKey: string; disabled?: boolean }>();
const emit = defineEmits<{ "update:profile": [value: AccountProfile]; "update:media": [value: AccountMediaPreferences] }>();
const writing = computed(() => articleWritingValue(props.profile.writingStyle, props.media.text?.structure));
const notes = computed(() => parseTailConfigFromNotes(props.profile.constraints.notes));
const fields = computed(() => ACCOUNT_MEDIA_PREFERENCE_MODULES.find((item) => item.key === props.contentType)?.fields ?? []);
const options = (values: readonly string[]) => values.map((value) => ({ value, label: value }));
function changeProfile(patch: Partial<AccountProfile>) { emit("update:profile", { ...props.profile, ...patch }); }
function changeWriting(value: string | null) {
  changeProfile({ writingStyle: value ?? "" });
  const text = { ...props.media.text };
  delete text.structure;
  if (isLegacyLengthPreset(text.lengthPreference)) delete text.lengthPreference;
  emit("update:media", { ...props.media, text });
}
function setText(key: "referenceStyle" | "lengthPreference", value: string) {
  emit("update:media", { ...props.media, text: { ...props.media.text, [key]: value } });
}
function mediaValue(key: string) {
  const media = props.media[props.contentType as keyof AccountMediaPreferences] as Record<string, unknown> | undefined;
  return String(media?.[key] ?? (props.contentType === "image" && key === "style" ? props.profile.visualStyle : "") ?? "");
}
function setMedia(key: string, value: string) {
  const module = props.contentType as keyof AccountMediaPreferences;
  emit("update:media", { ...props.media, [module]: { ...props.media[module], [key]: value } });
}
function changeTail(patch: Partial<typeof notes.value.config>) {
  changeProfile({ constraints: { ...props.profile.constraints, notes: composeNotesWithTailConfig(notes.value.cleanedNotes, { ...notes.value.config, ...patch }) } });
}
</script>

<template>
  <div class="space-y-7">
    <section class="space-y-4" aria-label="表达风格">
      <h4 class="text-[16px] font-semibold leading-6">表达风格</h4>
      <div class="grid items-start gap-x-6 gap-y-4 sm:grid-cols-2">
        <template v-if="contentType === 'article'">
          <AppFormItem label="文章写法"><ArticleWritingEditor :value="writing" :disabled="disabled" @update:value="changeWriting" /></AppFormItem>
          <AppFormItem label="来源呈现"><AppAutoComplete :value="media.text?.referenceStyle ?? ''" :options="options(['文内标注', '文末列出来源', '文内标注并附来源列表'])" :disabled="disabled" :maxlength="1000" aria-label="来源呈现" placeholder="按内容决定" @update:value="setText('referenceStyle', $event)" /></AppFormItem>
          <AppFormItem v-if="media.text?.lengthPreference" label="已有节奏要求"><AppTextarea :value="media.text.lengthPreference" :rows="2" :maxlength="1000" :disabled="disabled" aria-label="已有节奏要求" @update:value="setText('lengthPreference', $event)" /></AppFormItem>
          <AppFormItem v-if="profile.visualStyle" label="已有配图风格"><AppTextarea :value="profile.visualStyle" @update:value="changeProfile({ visualStyle: $event })" :disabled="disabled" :rows="2" :maxlength="4000" aria-label="已有配图风格" /></AppFormItem>
        </template>
        <template v-else><AppFormItem v-for="field in fields" :key="field.key" :label="field.label"><AppAutoComplete :value="mediaValue(field.key)" :options="options(field.options ?? [])" :disabled="disabled" :maxlength="1000" :aria-label="field.label" @update:value="setMedia(field.key, $event)" /></AppFormItem></template>
      </div>
    </section>
    <section v-if="contentType === 'article'" class="space-y-4" aria-label="文末附加">
      <h4 class="text-[16px] font-semibold leading-6">文末附加</h4>
      <div class="grid gap-4 sm:grid-cols-2">
        <div v-if="platformKey === 'wechat_mp'" class="grid content-start gap-4 sm:row-span-2 sm:grid-rows-subgrid">
          <AppFormItem><template #label><AccountFieldLabel label="关注提醒" help="在文章末尾显示关注文案。" /></template><AppSwitch :checked="notes.config.followEnabled" :disabled="disabled" aria-label="关注提醒" @update:checked="changeTail({ followEnabled: $event })" /></AppFormItem>
          <AppFormItem v-if="notes.config.followEnabled" label="关注文案"><AppInput :value="notes.config.followText" :disabled="disabled" :maxlength="1000" placeholder="欢迎关注，获取更多相关内容。" aria-label="关注文案" @update:value="changeTail({ followText: $event })" /></AppFormItem>
        </div>
        <div class="grid content-start gap-4 sm:row-span-2 sm:grid-rows-subgrid">
          <AppFormItem label="风险提示"><AppSelect :value="notes.config.riskMode" :options="[{value:'auto',label:'按内容判断'},{value:'on',label:'添加提示'},{value:'off',label:'不添加'}]" :disabled="disabled" aria-label="风险提示" @update:value="changeTail({ riskMode: $event as 'auto' | 'on' | 'off' })" /></AppFormItem>
          <AppFormItem v-if="notes.config.riskMode !== 'off'" label="风险文案"><AppInput :value="notes.config.riskText" :disabled="disabled" :maxlength="1000" placeholder="选填" aria-label="风险文案" @update:value="changeTail({ riskText: $event })" /></AppFormItem>
        </div>
      </div>
    </section>
  </div>
</template>
