<script setup lang="ts">
import TaskListPageView from "./TaskListPageView.vue";
import { useTasksPageRuntime } from "../model/runtime/useTasksPageRuntime";

const { feed, page, filters, search, loading, error, change, setSearch, paginate, refresh } = useTasksPageRuntime();
</script>

<template>
  <TaskListPageView
    :page="page"
    :filters="filters"
    :search="search"
    :loading="loading"
    :error="error || feed.error || (!feed.memberKey ? '当前空间的任务已不可访问' : '')"
    @change="change"
    @search="setSearch"
    @paginate="paginate"
    @refresh="refresh"
  />
</template>
