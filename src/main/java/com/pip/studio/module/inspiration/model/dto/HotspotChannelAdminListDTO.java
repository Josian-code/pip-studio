package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 后台热点渠道分页列表。
 */
@Value
@Builder
public class HotspotChannelAdminListDTO {

    List<HotspotChannelAdminDTO> items;

    Long total;

    Integer limit;

    Integer offset;
}
