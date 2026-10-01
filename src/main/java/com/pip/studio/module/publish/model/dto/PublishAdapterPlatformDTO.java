package com.pip.studio.module.publish.model.dto;

import java.util.List;

/**
 * 一个连接器针对明确真实平台的代码声明，不含端点、凭据、账号或线上健康。
 *
 * @param adapterKey 明确连接器
 * @param version 本实例部署版本
 * @param platformKey 查询的真实平台
 * @param platformIdentitySupported 是否被本声明认可，空组合不能推断支持
 * @param combinations 仅该平台的交付组合
 * @param resultQuerySupported 是否已实现结果查询
 * @param providerIdempotencySupported 是否声明供应商幂等已经实现
 * @param revokeSupported 是否已实现平台侧撤回
 */
public record PublishAdapterPlatformDTO(String adapterKey, int version, String platformKey,
        boolean platformIdentitySupported, List<PublishAdapterDescriptorDTO.CombinationDTO> combinations,
        boolean resultQuerySupported, boolean providerIdempotencySupported, boolean revokeSupported) {}
