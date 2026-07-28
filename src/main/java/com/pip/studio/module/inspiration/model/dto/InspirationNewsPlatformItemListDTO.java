package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 资讯选题后台平台热点数据分页结果。
 */
@Value
@Builder
public class InspirationNewsPlatformItemListDTO {

    List<InspirationNewsPlatformItemDTO> items;
    Long total;
    Integer limit;
    Integer offset;
}
