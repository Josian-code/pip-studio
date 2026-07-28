package com.pip.studio.module.inspiration.model.vo;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 社交引用内容的有界快照。
 */
@Value
@Builder
public class InspirationSocialQuoteVO {

    String sourcePostId;
    InspirationSocialAuthorVO author;
    String body;
    List<InspirationMediaVO> media;
}
