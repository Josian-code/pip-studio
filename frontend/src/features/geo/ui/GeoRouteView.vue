<script setup lang="ts">
import { PageSurface } from "@/shared/ui";

import "../styles/GeoRouteView.css";

defineOptions({ name: "GeoRouteView" });

const planningItems = [
  {
    title: "客户投放需求",
    description: "承接客户的投放目标、创作类型、预算周期和投放约束。",
  },
  {
    title: "账号资源匹配",
    description: "按平台、领域、账号调性、风险等级和历史表现匹配资源。",
  },
  {
    title: "素材审核执行",
    description: "在投放前完成素材合规、平台规则和账号适配检查。",
  },
  {
    title: "数据复盘结算",
    description: "沉淀曝光、互动、转化、成本和执行记录，支撑复盘。",
  },
] as const;
</script>

<template>
  <PageSurface compact>
    <section class="geo-page" aria-labelledby="geo-page-title">
      <header class="geo-page__header">
        <h1 id="geo-page-title">GEO</h1>
        <p>
          账号资源投放模块预留。后续用于把平台自有或授权账号资源、客户投放需求、内容审核、执行记录和数据复盘串起来。
        </p>
      </header>

      <section class="geo-placeholder-card studio-card-base" aria-label="GEO 模块规划">
        <div class="geo-placeholder-card__main">
          <p class="geo-placeholder-card__eyebrow">功能规划中</p>
          <div class="geo-placeholder-card__title">
            <h2>账号资源投放</h2>
            <p>
              客户选择投放目标和可用资源范围，由平台完成账号匹配、素材审核、投放执行和效果回收。
            </p>
          </div>

          <dl class="geo-planning-list">
            <div v-for="item in planningItems" :key="item.title" class="geo-planning-list__item">
              <dt>{{ item.title }}</dt>
              <dd>{{ item.description }}</dd>
            </div>
          </dl>
        </div>

        <aside class="geo-placeholder-card__aside" aria-label="当前状态">
          <span>当前状态</span>
          <strong>入口已预留</strong>
          <p>真实投放流程、账号资源池、审核规则和结算口径确认后再接入业务能力。</p>
        </aside>
      </section>
    </section>
  </PageSurface>
</template>
