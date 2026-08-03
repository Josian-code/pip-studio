package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 灵感资讯后台批量治理当前运行参数。
 */
@Value
@Builder
public class InspirationAdminBatchPolicyVO {

    String configVersion;
    Integer maxTargets;
    Integer previewTtlSeconds;
    Integer chunkSize;
    Integer maxConcurrency;
    Integer objectTimeoutSeconds;
    Integer jobTimeoutSeconds;
    Integer maxRetries;
    String source;
    LocalDateTime asOfTime;
}
