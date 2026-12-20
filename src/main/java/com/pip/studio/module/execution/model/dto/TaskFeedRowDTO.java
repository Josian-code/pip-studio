package com.pip.studio.module.execution.model.dto;

import lombok.Data;
import java.time.LocalDateTime;

/** 只读任务投影。分页选出组之后才展开各目标，空页也可带回统计。 */
@Data
public class TaskFeedRowDTO {
    private Long jobId;
    private String type;
    private Long commandId;
    private Long accountId;
    private String accountName;
    private String platformKey;
    private String platformName;
    private String title;
    private String itemId;
    private String candidateBodyId;
    private String retryOfCommandId;
    private String status;
    private boolean cancelRequested;
    private Long planId;
    private Long targetId;
    private String deliveryAction;
    private boolean released;
    private boolean retryAllowed;
    private String resultStatus;
    private Integer imageTotal;
    private String imagePositions;
    private String groupKey;
    private String bucket;
    private String failureKey;
    private boolean inFlight;
    private boolean completed;
    private boolean preview;
    private boolean notifyChange;
    private boolean hasNext;
    private Long sortId;
    private LocalDateTime createdAt;
    private LocalDateTime changedAt;
    private String resultVersion;
    private long allCount;
    private long attentionCount;
    private long activeCount;
    private long recentCount;
    private boolean anyInFlight;
    private String revision;
    private LocalDateTime asOf;
}
