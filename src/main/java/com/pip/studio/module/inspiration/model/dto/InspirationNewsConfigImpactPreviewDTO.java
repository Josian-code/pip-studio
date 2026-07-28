package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 资讯选题基础配置影响预览结果。
 */
@Value
@Builder
public class InspirationNewsConfigImpactPreviewDTO {

    String configType;

    String riskLevel;

    String impactPreviewJson;
}
