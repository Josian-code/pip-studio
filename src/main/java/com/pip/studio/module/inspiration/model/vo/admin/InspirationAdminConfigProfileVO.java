package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台策略档案响应。
 */
@Value
@Builder
public class InspirationAdminConfigProfileVO {

    Long profileId;
    String configType;
    String title;
    String summary;
    Long operatorUserId;
    LocalDateTime createTime;
    LocalDateTime updateTime;
    /** 实际消费的可编辑字段，不包含私有配方。 */
    java.util.List<com.pip.studio.module.inspiration.model.dto.InspirationConfigFieldDTO> fields;
    com.fasterxml.jackson.databind.JsonNode values;
}
