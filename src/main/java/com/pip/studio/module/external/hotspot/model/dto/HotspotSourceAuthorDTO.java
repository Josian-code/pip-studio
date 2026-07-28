package com.pip.studio.module.external.hotspot.model.dto;

import com.pip.studio.common.util.JsonPayloads;

/**
 * 来源条目的结构化作者信息。
 *
 * @param name      作者名称
 * @param url       作者主页
 * @param avatarUrl 作者头像地址
 */
public record HotspotSourceAuthorDTO(
        String name,
        String url,
        String avatarUrl
) {

    public HotspotSourceAuthorDTO {
        name = JsonPayloads.valueOrEmpty(name);
        url = JsonPayloads.valueOrEmpty(url);
        avatarUrl = JsonPayloads.valueOrEmpty(avatarUrl);
    }
}
