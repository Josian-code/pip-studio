package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.WorkspaceRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.model.dto.ContentBodyCapabilityRefDTO;
import com.pip.studio.module.content.model.dto.ContentCreationCapabilityDTO;
import com.pip.studio.module.content.service.production.ContentProductionRegistry;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.EnumMap;

/** 内容 Owner 提供只读能力，不引入 publish 反向调用或跨模块 Entity。 */
@Service
@RequiredArgsConstructor
public class ContentCapabilityService {
    private final WorkspaceService workspaceService;
    private final CreationModelSelectionService modelSelectionService;
    private final TbContentItemMapper itemMapper;
    private final TbContentBodyMapper bodyMapper;
    private final ContentRevisionService revisionService;
    private final ContentProductionRegistry productionRegistry;

    /**
     * 查询新创作的四种目标形式及托管默认条件；不生成、不收费、不初始化空间。
     *
     * @param context 明确空间与操作者
     * @return 形式能力；视频、音频只保留契约，始终不可创作
     */
    public List<ContentCreationCapabilityDTO> creationCapabilities(WorkspaceRequestContext context) {
        requireContext(context);
        var member = workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.CONTENT_READ);
        boolean writable = WorkspaceRoleEnum.fromValue(member.role()).orElseThrow().getPermissions()
                .contains(WorkspacePermissionEnum.CONTENT_WRITE);
        var selections = new EnumMap<CreationModelRoleEnum, ModelSelectionPreviewDTO>(CreationModelRoleEnum.class);
        return Arrays.stream(CreationContentTypeEnum.values()).map(type -> {
            var descriptor = productionRegistry.descriptor(type);
            boolean implemented = descriptor.isPresent();
            List<PublishCapabilityReasonEnum> reasons = new ArrayList<>();
            if (!writable) {
                reasons.add(PublishCapabilityReasonEnum.PERMISSION_MISSING);
            }
            if (!implemented) {
                reasons.add(PublishCapabilityReasonEnum.CONTENT_TYPE_UNIMPLEMENTED);
            } else if (writable) {
                var role = descriptor.orElseThrow().modelRole();
                var selection = selections.computeIfAbsent(role,
                        key -> modelSelectionService.preview(context, key, null, null));
                if (selection == null || selection.source() != CreationModelSourceEnum.MANAGED
                        || selection.configurationId() == null && selection.reason() == ModelSelectionReasonEnum.CONFIGURED) {
                    reasons.add(PublishCapabilityReasonEnum.MODEL_CONFIGURATION_MISSING);
                } else if (selection.reason() != ModelSelectionReasonEnum.CONFIGURED) {
                    reasons.add(modelReason(selection.reason()));
                }
            }
            return new ContentCreationCapabilityDTO(type, implemented, reasons.isEmpty(), List.copyOf(reasons));
        }).toList();
    }

    /**
     * 读取明确正文在当前空间的身份和版本；不加载完整正文，不判断成品检查已通过。
     *
     * @param context 明确空间与操作者
     * @param contentBodyId 正文 ID
     * @return 可变版本引用；不存在、跨空间或作品已删除时统一拒绝
     */
    public ContentBodyCapabilityRefDTO bodyReference(WorkspaceRequestContext context, Long contentBodyId) {
        requireContext(context);
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.CONTENT_READ);
        if (contentBodyId == null || contentBodyId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbContentBody body = bodyMapper.selectOne(Wrappers.<TbContentBody>lambdaQuery()
                .select(TbContentBody::getId, TbContentBody::getContentItemId, TbContentBody::getVersion,
                        TbContentBody::getVersionNo, TbContentBody::getSchemaVersion)
                .eq(TbContentBody::getId, contentBodyId).eq(TbContentBody::getWorkspaceId, context.getWorkspaceId()));
        if (body == null || body.getContentItemId() == null) {
            throw new BusinessException(Code.CONTENT_ITEM_NOT_FOUND);
        }
        TbContentItem item = itemMapper.selectOne(Wrappers.<TbContentItem>lambdaQuery()
                .select(TbContentItem::getId, TbContentItem::getContentType, TbContentItem::getVersion,
                        TbContentItem::getRevisionSchemaVersion)
                .eq(TbContentItem::getId, body.getContentItemId())
                .eq(TbContentItem::getWorkspaceId, context.getWorkspaceId()));
        if (item == null) {
            throw new BusinessException(Code.CONTENT_ITEM_NOT_FOUND);
        }
        if (item.getRevisionSchemaVersion() != null || body.getSchemaVersion() != null) {
            if (item.getRevisionSchemaVersion() == null || body.getSchemaVersion() == null) {
                throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            }
            var revision = revisionService.detail(context, contentBodyId);
            return new ContentBodyCapabilityRefDTO(item.getId(), body.getId(),
                    revision.document().contentType().getValue(), item.getVersion(),
                    body.getVersion(), body.getVersionNo());
        }
        String type = ContentService.CONTENT_TYPE_STICKER_POST.equals(item.getContentType())
                ? CreationContentTypeEnum.IMAGE.getValue() : item.getContentType();
        return new ContentBodyCapabilityRefDTO(item.getId(), body.getId(), type, item.getVersion(),
                body.getVersion(), body.getVersionNo());
    }

    private PublishCapabilityReasonEnum modelReason(ModelSelectionReasonEnum reason) {
        return switch (reason) {
            case DEFAULT_MISSING, WORKSPACE_PROFILE_UNAVAILABLE -> PublishCapabilityReasonEnum.MODEL_CONFIGURATION_MISSING;
            case POLICY_DISABLED -> PublishCapabilityReasonEnum.MODEL_POLICY_DISABLED;
            case ENDPOINT_UNAVAILABLE -> PublishCapabilityReasonEnum.MODEL_ENDPOINT_UNAVAILABLE;
            case ENDPOINT_CHANGED -> PublishCapabilityReasonEnum.MODEL_ENDPOINT_CHANGED;
            case PROTOCOL_UNSUPPORTED -> PublishCapabilityReasonEnum.MODEL_PROTOCOL_UNSUPPORTED;
            case PRICE_UNAVAILABLE -> PublishCapabilityReasonEnum.MODEL_PRICE_UNAVAILABLE;
            case CONFIGURED -> throw new IllegalArgumentException("Configured model has no blocker");
        };
    }

    private void requireContext(WorkspaceRequestContext context) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
    }
}
