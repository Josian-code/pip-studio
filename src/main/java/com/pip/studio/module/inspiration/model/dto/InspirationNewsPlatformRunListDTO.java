package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 资讯选题后台平台采集记录分页结果。
 */
@Value
@Builder
public class InspirationNewsPlatformRunListDTO {

    List<InspirationNewsPlatformRunDTO> items;
    Long total;
    Integer limit;
    Integer offset;
}
