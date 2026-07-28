package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 管理后台热点失败证据离线回放响应。
 */
@Value
@Builder
@Schema(name = "AdminHotspotFailureReplayVO", description = "管理后台热点失败证据离线回放响应")
public class AdminHotspotFailureReplayVO {

    @Schema(description = "采集记录 ID")
    Long collectRecordId;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "采集模式")
    String collectMode;

    @Schema(description = "解析器版本")
    String parserVersion;

    @Schema(description = "回放是否成功")
    Boolean success;

    @Schema(description = "解析条目数量")
    Integer itemCount;

    @Schema(description = "最多十条样例标题")
    List<String> sampleTitles;

    @Schema(description = "结构化诊断 JSON")
    String diagnosticJson;

    @Schema(description = "错误码")
    Integer errorCode;

    @Schema(description = "错误摘要")
    String errorMessage;

    @Schema(description = "回放期间是否访问外部网络，正常必须为 false")
    Boolean networkAccessed;
}
