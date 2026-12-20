package com.pip.studio.module.execution.model.vo;

import java.util.List;

/** 以任务组为单位的历史页。游标只定位已经授权的排序范围。 */
public record WorkspaceTaskPageVO(String workspaceId, List<WorkspaceTaskVO> tasks,
                                  TaskOverviewVO.Counts counts, String nextCursor) {}
