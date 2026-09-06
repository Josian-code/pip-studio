package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 资讯选题后台渠道结构化采集配置字段。
 */
@Value
@Builder
public class InspirationAdminChannelConfigFieldVO {

    String fieldKey;
    String label;
    String inputType;
    String description;
    String placeholder;
    Boolean required;
    Boolean configured;
    Boolean writeOnly;
    Object value;
    List<String> options;
}
