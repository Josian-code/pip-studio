package com.pip.studio.module.billing.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * 单次 dispatch 后的内部回执身份，禁止作为 Controller 请求或响应。
 *
 * @param workspaceId 原始空间
 * @param stepId 已开始步骤
 * @param dispatchToken 单次调用凭证，仅用于回填该次结果，不是重试授权
 */
public record QuotaStepDispatchDTO(Long workspaceId, Long stepId, @JsonIgnore String dispatchToken) {
    @Override
    public String toString() {
        return "QuotaStepDispatchDTO[stepId=" + stepId + "]";
    }
}
