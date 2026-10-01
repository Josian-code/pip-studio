package com.pip.studio.module.publish.model.dto;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import java.util.List;

/**
 * 当前 API 实例的静态兼容检查，不表示 worker 就绪或平台在线。
 *
 * @param descriptor 找到的已部署声明；未知适配器为空
 * @param combination 唯一匹配的真实组合；没有或歧义时为空
 * @param blockedReasons 版本、平台组合或规则超出实现范围的缺口
 */
public record PublishAdapterCompatibilityDTO(PublishAdapterDescriptorDTO descriptor,
        PublishAdapterDescriptorDTO.CombinationDTO combination, List<PublishCapabilityReasonEnum> blockedReasons) {
}
