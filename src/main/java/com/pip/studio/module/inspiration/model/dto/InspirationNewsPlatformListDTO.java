package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 资讯选题后台平台聚合分页列表。
 */
@Value
@Builder
public class InspirationNewsPlatformListDTO {

    List<InspirationNewsPlatformDTO> items;

    Long total;

    Integer limit;

    Integer offset;
}
