package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import java.util.List;

/**
 * 内容形式的本地创作条件；不带来源类型白名单，不代替生成 Command 的预算与输入检查。
 *
 * @param contentType 目标形式
 * @param productionImplemented 是否已有真实生产实现
 * @param canCreate 当前成员有写权限且所需模型配置非空，不保证调用成功
 * @param blockedReasons 创作缺口
 */
public record ContentCreationCapabilityDTO(CreationContentTypeEnum contentType, boolean productionImplemented,
        boolean canCreate, List<PublishCapabilityReasonEnum> blockedReasons) {
}
