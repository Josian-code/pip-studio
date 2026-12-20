package com.pip.studio.module.execution.model.vo;

import java.util.List;

/** 工作台轻量快照。计数覆盖权限范围内全部组，列表仅返回各分组的前几项。 */
public record TaskOverviewVO(String workspaceId, String revision, String asOf, Counts counts,
                             boolean inFlight, List<WorkspaceTaskVO> attention, List<WorkspaceTaskVO> active,
                             List<WorkspaceTaskVO> recent, List<Change> changes, List<Reference> related) {
    /** 已结束包含取消和已忽略的失败，recent 只含有结果的完成组。 */
    public record Counts(long all, long attention, long active, long ended, long recent) {}

    /** 作品和最近创作仅按确切标识匹配在途任务，避免为每张卡片另发查询。 */
    public record Reference(String itemId, String commandId, String jobId, String bucket, String stageLabel) {}

    /** 上次成功读取后进入终态或需人工处理的组，仅供触发工作台内一次性提示。 */
    public record Change(String groupKey, String version, String bucket, String category,
                         String jobId, List<String> jobIds, WorkspaceTaskVO.Locator locator) {}
}
