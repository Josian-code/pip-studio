package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

/**
 * 资讯选题后台单字段变更摘要。
 */
@Value
@Builder
public class InspirationAdminFieldChangeVO {

    String fieldCode;
    String fieldName;
    String beforeValue;
    String afterValue;
    Boolean highRisk;
}
