package com.pip.studio.module.account.model.dto;

import lombok.Data;

/** 当前 Workspace/规则 CAS 下按单范围、单决定去重材料的意见数量；不表示验收通过。 */
@Data
public class PlatformIntegrationOpinionCountDTO {
    private String scope;
    private String decision;
    private Long submissionCount;
}
