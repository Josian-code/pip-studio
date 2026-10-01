package com.pip.studio.module.account.model.dto;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import java.util.List;

/**
 * 已部署代码的只读依赖结论，不证明规则生效、全实例健康或平台实号可用。
 *
 * @param platformIdentitySupported 连接器是否明确声明该真实平台；false 禁止导入
 * @param adapterVersion 本实例连接器版本，未部署为空
 * @param missingCapabilities 版本、组合、字段、样式、流水线等缺口；只可显式接受为休眠草稿
 */
public record PlatformConfigDependencyDTO(boolean platformIdentitySupported, Integer adapterVersion,
        List<PublishCapabilityReasonEnum> missingCapabilities) {}
