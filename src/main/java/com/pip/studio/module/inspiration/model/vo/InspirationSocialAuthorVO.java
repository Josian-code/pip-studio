package com.pip.studio.module.inspiration.model.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 社交内容作者信息。
 */
@Value
@Builder
public class InspirationSocialAuthorVO {

    String name;
    String handle;
    String avatarUrl;
    Boolean verified;
}
