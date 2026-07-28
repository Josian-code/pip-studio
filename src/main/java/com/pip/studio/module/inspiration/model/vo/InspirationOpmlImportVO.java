package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * OPML 异步导入提交结果。
 */
@Value
@Builder
@Schema(name = "InspirationOpmlImportVO", description = "OPML 异步导入提交结果")
public class InspirationOpmlImportVO {

    Long jobId;
    Long workspaceId;
    String status;
    Integer selectedCount;
    String message;
}
