package com.pip.studio.module.publish.service.adapter;

import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;

/**
 * 发布适配器的代码注册边界。本接口只负责能力声明，不伪造 execute/query 的空实现。
 * 冻结包、Attempt 与阶段执行契约由 DP-016～018 落地后接入，不接收凭据或任意 HTTP 地址。
 */
public interface PublishAdapterDefinition {
    /** 返回与实际依赖实现一致的不可变声明；不得调用平台、数据库或模型。 */
    PublishAdapterDescriptorDTO descriptor();
}
