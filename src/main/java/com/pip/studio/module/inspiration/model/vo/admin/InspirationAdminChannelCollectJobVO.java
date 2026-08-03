package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

/**
 * 灵感资讯后台单渠道任务受理结果。
 */
@Value
@Builder
public class InspirationAdminChannelCollectJobVO {

    Long channelId;
    String channelKey;
    String action;
    Boolean accepted;
    Boolean alreadyActive;
    Long commandId;
    String commandStatus;
    Long jobId;
    String jobStatus;
    String traceId;
    String message;
}
