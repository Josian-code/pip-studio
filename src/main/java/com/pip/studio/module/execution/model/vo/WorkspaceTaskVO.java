package com.pip.studio.module.execution.model.vo;

import java.util.List;

/** 我的任务业务摘要。只给出白名单定位字段，严禁传输原始请求、模型响应和发布载荷。 */
public record WorkspaceTaskVO(
        String groupKey, String workspaceId, String jobId, String type, String category, String displayType,
        String title, String accountName, String bucket, String status, String resultStatus,
        String stageLabel, String createdAt, String changedAt, String version,
        boolean inFlight, Progress progress, Locator locator, List<Target> targets, List<String> actions) {

    /** 分母与本次冻结的图片步骤一致，positions 是已结算且有素材的页码。 */
    public record Progress(int done, int total, List<Integer> positions) {}

    /** 前端仅按业务类型映射到固定路由。 */
    public record Locator(String commandId, String itemId, String candidateBodyId, String planId,
                          String targetId, String retryOfCommandId) {}

    /** 每个发布目标保留独立的执行和投递事实。 */
    public record Target(String targetId, String jobId, String platformName, String accountId, String accountName,
                         String action, String actionLabel, String resultStatus, String stageLabel, String changedAt,
                         boolean canPrepareAgain) {}
}
