package com.pip.studio.module.external.publish.client;

import com.pip.studio.module.external.publish.model.dto.PublishProviderQueryTargetDTO;
import com.pip.studio.module.external.publish.model.dto.PublishProviderStatusEventDTO;

import java.util.Optional;

/** 平台协议的只读审核查询。实现负责认证响应，不能从本地回执推断第三方状态。 */
public interface PublishProviderQueryClient {
    /** 当前实现支持的协议键。 */
    String adapterKey();

    /** 与原投递 Worker 绑定的协议版本一致才能查询。 */
    int adapterVersion();

    /**
     * 仅查询既有投稿引用，不执行上传、投稿或重试。
     * 空值表示平台仍未提供新状态；非空事件必须经协议边界认证。
     */
    Optional<PublishProviderStatusEventDTO> query(PublishProviderQueryTargetDTO request);
}
