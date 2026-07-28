package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageMapper;
import com.pip.studio.module.publish.model.dto.PublishAttemptRefDTO;
import com.pip.studio.module.publish.model.dto.PublishPackageRefDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 发布模块跨模块引用查询服务。
 */
@Service
@RequiredArgsConstructor
public class PublishReferenceService {

    private final TbPublishPackageMapper publishPackageMapper;
    private final TbPublishAttemptMapper publishAttemptMapper;

    /**
     * 校验发布包属于指定工作空间并返回跨模块引用快照。
     *
     * @param workspaceId       工作空间 ID
     * @param publishPackageId 发布包 ID
     * @return 发布包引用快照；发布包 ID 为空时返回 null
     */
    public PublishPackageRefDTO requirePublishPackageRef(Long workspaceId, Long publishPackageId) {
        if (publishPackageId == null) {
            return null;
        }
        TbPublishPackage publishPackage = publishPackageMapper.selectOne(new LambdaQueryWrapper<TbPublishPackage>()
                .eq(TbPublishPackage::getWorkspaceId, workspaceId)
                .eq(TbPublishPackage::getId, publishPackageId)
                .last("limit 1"));
        if (publishPackage == null) {
            throw new BusinessException(Code.PUBLISH_PACKAGE_NOT_FOUND);
        }
        return toPublishPackageRef(publishPackage);
    }

    /**
     * 校验发布尝试属于指定工作空间并返回跨模块引用快照。
     *
     * @param workspaceId       工作空间 ID
     * @param publishAttemptId 发布尝试 ID
     * @return 发布尝试引用快照；发布尝试 ID 为空时返回 null
     */
    public PublishAttemptRefDTO requirePublishAttemptRef(Long workspaceId, Long publishAttemptId) {
        if (publishAttemptId == null) {
            return null;
        }
        TbPublishAttempt publishAttempt = publishAttemptMapper.selectOne(new LambdaQueryWrapper<TbPublishAttempt>()
                .eq(TbPublishAttempt::getWorkspaceId, workspaceId)
                .eq(TbPublishAttempt::getId, publishAttemptId)
                .last("limit 1"));
        if (publishAttempt == null) {
            throw new BusinessException(Code.PUBLISH_ATTEMPT_INVALID);
        }
        return toPublishAttemptRef(publishAttempt);
    }

    private PublishPackageRefDTO toPublishPackageRef(TbPublishPackage publishPackage) {
        if (publishPackage == null || publishPackage.getId() == null) {
            return null;
        }
        return new PublishPackageRefDTO(
                publishPackage.getId(),
                publishPackage.getWorkspaceId(),
                publishPackage.getContentItemId(),
                publishPackage.getPlatformAccountId()
        );
    }

    private PublishAttemptRefDTO toPublishAttemptRef(TbPublishAttempt publishAttempt) {
        if (publishAttempt == null || publishAttempt.getId() == null) {
            return null;
        }
        return new PublishAttemptRefDTO(
                publishAttempt.getId(),
                publishAttempt.getWorkspaceId(),
                publishAttempt.getPublishPackageId(),
                publishAttempt.getStatus(),
                publishAttempt.getActionType(),
                publishAttempt.getExternalRefId(),
                publishAttempt.getTraceId()
        );
    }
}
