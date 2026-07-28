package com.pip.studio.module.inspiration.model.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 社交内容关系语义。
 */
@Value
@Builder
public class InspirationSocialContextVO {

    InspirationSocialAuthorVO author;
    String relationType;
    String replyToSourceId;
    String repostSourceId;
    String sourcePostId;
    String sourceThreadId;
    InspirationSocialQuoteVO quotedPost;
}
