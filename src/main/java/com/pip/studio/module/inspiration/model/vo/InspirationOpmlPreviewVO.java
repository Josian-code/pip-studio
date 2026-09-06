package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * OPML 安全解析预览。
 */
@Value
@Builder
@Schema(name = "InspirationOpmlPreviewVO", description = "OPML 安全解析预览")
public class InspirationOpmlPreviewVO {

    String previewToken;
    Integer totalCount;
    Integer importableCount;
    Integer duplicateCount;
    Integer existingCount;
    Integer invalidCount;
    Integer expiresInSeconds;

    @Builder.Default
    List<InspirationOpmlPreviewItemVO> items = List.of();
}
