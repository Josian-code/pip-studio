package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

/**
 * 灵感资讯后台批量治理单对象结果。
 */
@Value
@Builder
public class InspirationAdminBatchResultItemVO {

    Long channelId;
    String channelKey;
    String status;
    /** 仅批量恢复返回，区别于批量派发状态。 */
    String recoveryStatus;
    String reasonCode;
    String message;
}
