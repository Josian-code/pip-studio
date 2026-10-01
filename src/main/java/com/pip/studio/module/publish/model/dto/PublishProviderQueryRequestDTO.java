package com.pip.studio.module.publish.model.dto;

import lombok.Data;

/** 已受理投稿的只读查询定位；不得包含用户输入的任意平台地址。 */
@Data
public class PublishProviderQueryRequestDTO {
    private Long workspaceId;
    private Long attemptId;
    private Long packageVersionId;
    private Long platformAccountId;
    private String platformKey;
    private String adapterKey;
    private Integer adapterVersion;
    private String externalRefId;
}
