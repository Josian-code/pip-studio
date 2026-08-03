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
    String reasonCode;
    String message;
}
