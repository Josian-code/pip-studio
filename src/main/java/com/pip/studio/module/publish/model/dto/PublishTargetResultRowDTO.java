package com.pip.studio.module.publish.model.dto;

import lombok.Data;
import java.time.LocalDateTime;

/** 数据库有界结果投影，列白名单不包含载荷、媒体路径、URL、错误文本或凭据。 */
@Data
public class PublishTargetResultRowDTO {
    private Long targetId;
    private Long accountId;
    private Long claimId;
    private String claimStatus;
    private Long claimVersion;
    private String platformKey;
    private String platformName;
    private String accountName;
    private String sceneKey;
    private String deliveryAction;
    private Long packageVersionId;
    private String packageStatus;
    private Long attemptId;
    private Long attemptJobId;
    private Long commandId;
    private String attemptStatus;
    private String attemptStep;
    private String externalRefId;
    private LocalDateTime startedTime;
    private LocalDateTime finishedTime;
    private Long receiptId;
    private String receiptType;
    private String receiptStatus;
    private LocalDateTime receivedTime;
    private Long providerReceiptId;
    private String providerStatus;
    /** 发布结果和工作台共用的回执结论，不由任务执行状态推断。 */
    private String resultStatus;
}
