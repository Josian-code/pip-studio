<script setup lang="ts">
import { computed, ref } from "vue";
import { Download, Puzzle, Search } from "lucide-vue-next";
import { AppButton, AppInput, AppModal } from "@/shared/ui";
import { publishDestinations } from "@/shared/config/publishDestinations";

const props = defineProps<{ platformKey?: string | undefined }>();
const open = ref(false);
const connected = ref("");
const query = ref("");
const download = `${import.meta.env.BASE_URL}assets/connector/pip-publisher.zip`;
const extensionPage = /Edg\//.test(navigator.userAgent) ? "edge://extensions/" : "chrome://extensions/";
const rows = Object.entries(publishDestinations);
const webCount = rows.filter(([, item]) => item.editor !== "app").length;
const visible = computed(() => rows.filter(([key, info]) =>
  (key + info.name).toLowerCase().includes(query.value.trim().toLowerCase())));
function detect(event: Event) {
  const version = (event.currentTarget as HTMLElement).dataset["pipPublisher"];
  if (version && /^\d+\.\d+\.\d+$/.test(version)) connected.value = version;
}
function show() {
  query.value = props.platformKey && publishDestinations[props.platformKey]?.name || "";
  open.value = true;
}
</script>

<template>
  <span data-pip-publisher="" @pip-publisher-ready="detect">
    <AppButton :icon="Puzzle" @click="show">{{ connected ? "助手已连接" : "发布助手" }}</AppButton>
  </span>
  <AppModal v-model:open="open" title="多平台发布助手" size="lg" :footer="null">
    <div class="publisher-help">
      <section class="publisher-install">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <strong>{{ connected ? "已连接当前页面 · v" + connected : "Chrome / Edge 桌面扩展" }}</strong>
          <a class="download" :href="download" download="pip-publisher.zip"><Download :size="16" />下载助手 ZIP</a>
        </div>
        <p>一个助手适配 {{ webCount }} 个网站的编辑入口。无需交出登录凭据，最后由你在平台提交。</p>
        <ol>
          <li>下载并解压，保留解压后的文件夹。</li>
          <li>在浏览器地址栏输入 <code>{{ extensionPage }}</code>，打开「开发者模式」，选择「加载已解压的扩展程序」，选中包含 manifest.json 的文件夹。</li>
          <li>将「Pip 发布助手」固定到工具栏，在本页点击它检查连接。</li>
          <li>确认发布包后，在任务结果点击「准备网页助手」。从工具栏选择平台，登录并打开空编辑器，再点助手填入。图片上传需要单独点击。</li>
        </ol>
        <p>无扩展、手机端或编辑器不兼容时，可在交接材料中复制文案、下载原图或使用系统分享。提交后请回工作台报告交接。</p>
      </section>
      <div class="flex flex-wrap items-center justify-between gap-2">
        <strong>平台使用方式</strong>
        <label class="flex items-center gap-2"><Search :size="16" /><AppInput v-model:value="query" type="search"
          placeholder="搜索渠道" aria-label="搜索渠道说明" /></label>
      </div>
      <p>这里列出已适配的交接方式。实际可用性以空间账号和发布页检查结果为准。</p>
      <div class="helper-directory">
        <p v-if="!query.trim() || /微信|公众号|telegram|机器人|草稿/i.test(query)">
          公众号连接后保存草稿，Telegram 频道授权机器人后发送。两者无需安装助手。
        </p>
        <div v-for="[key, item] in visible" :key="key" class="helper-row">
          <strong>{{ item.name }}</strong>
          <span>{{ item.editor === "app" ? "客户端" : "网页" }} · {{ [item.article && "图文", item.image && "图片"].filter(Boolean).join("、") }}</span>
          <p>{{ item.hint }}</p>
          <a v-if="item.download" :href="item.download" target="_blank" rel="noopener noreferrer">前往官方下载安装</a>
          <a v-if="item.editor !== 'app'" :href="item.article || item.image" target="_blank" rel="noopener noreferrer">打开平台</a>
        </div>
        <p v-if="!visible.length && !/微信|公众号|telegram|机器人|草稿/i.test(query)">未找到已适配的渠道。</p>
      </div>
    </div>
  </AppModal>
</template>

<style scoped>
.publisher-help, .publisher-install { display: grid; gap: 12px; font-size: 14px; line-height: 1.6; }
.publisher-install { background: hsl(var(--muted)); padding: 16px; border-radius: 12px; }
.publisher-help ol { list-style: decimal; padding-left: 20px; }
.publisher-help code { user-select: all; overflow-wrap: anywhere; }
.publisher-help p { color: var(--studio-ui-text-secondary); margin: 0; font-size: 13px; }
.publisher-help a { text-decoration: underline; text-underline-offset: 3px; }
.publisher-help .download { display: inline-flex; align-items: center; gap: 6px; padding: 8px 12px; border-radius: 8px; text-decoration: none; background: hsl(var(--primary)); color: hsl(var(--primary-foreground)); }
.helper-directory { max-height: min(34vh, 310px); overflow-y: auto; }
.helper-row { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 12px; border-top: 1px solid hsl(var(--border)); padding: 10px 0; }
.helper-row span, .helper-row a { font-size: 12px; }
.helper-row p { flex-basis: 100%; }
</style>
