<script setup lang="ts">
type ArticleInfo = {
  sourceTypeLabel?: string | undefined;
  sourceType?: string | undefined;
  updatedAt?: string | undefined;
};

type ArticleVersion = {
  id?: string | number | undefined;
  versionNo?: string | number | undefined;
  createdAt?: string | undefined;
};

type ArticleTask = {
  id?: string | number | undefined;
  displayType?: string | undefined;
  type?: string | undefined;
  statusLabel?: string | undefined;
  status?: string | undefined;
};

interface ArticleEditorSidebarProps {
  article: ArticleInfo;
  templateName?: string | undefined;
  versions?: ArticleVersion[] | undefined;
  articleTasks?: ArticleTask[] | undefined;
}

withDefaults(defineProps<ArticleEditorSidebarProps>(), {
  templateName: "",
  versions: () => [],
  articleTasks: () => [],
});
</script>

<template>
  <aside class="article-editor-sidebar">
    <section class="article-editor-side-panel">
      <span class="article-editor-side-kicker">文章信息</span>
      <dl>
        <div>
          <dt>来源</dt>
          <dd>{{ article.sourceTypeLabel || article.sourceType || "未知" }}</dd>
        </div>
        <div>
          <dt>模板</dt>
          <dd>{{ templateName }}</dd>
        </div>
        <div>
          <dt>最近更新</dt>
          <dd>{{ article.updatedAt || "暂无" }}</dd>
        </div>
      </dl>
    </section>

    <section class="article-editor-side-panel">
      <span class="article-editor-side-kicker">版本记录</span>
      <ul v-if="versions.length" class="article-editor-list">
        <li v-for="item in versions.slice(0, 6)" :key="item.id || item.versionNo">
          <strong>v{{ item.versionNo || "-" }}</strong>
          <span>{{ item.createdAt || "暂无时间" }}</span>
        </li>
      </ul>
      <p v-else class="article-editor-empty">暂无版本记录</p>
    </section>

    <section class="article-editor-side-panel">
      <span class="article-editor-side-kicker">关联任务</span>
      <ul v-if="articleTasks.length" class="article-editor-list">
        <li v-for="item in articleTasks.slice(0, 5)" :key="item.id">
          <strong>{{ item.displayType || item.type || "任务" }}</strong>
          <span>{{ item.statusLabel || item.status || "未知" }}</span>
        </li>
      </ul>
      <p v-else class="article-editor-empty">暂无关联任务</p>
    </section>
  </aside>
</template>
