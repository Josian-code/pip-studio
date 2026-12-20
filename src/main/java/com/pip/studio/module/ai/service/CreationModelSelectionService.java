package com.pip.studio.module.ai.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.mapper.TbWorkspaceModelProfileMapper;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceModelSelectionRefDTO;
import com.pip.studio.module.external.ai.client.ManagedModelEndpointClient;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** 新创作显式模型来源选择，不复用旧默认空间和隐式 active Profile 的运行行为。 */
@Service
@RequiredArgsConstructor
public class CreationModelSelectionService {
    /** 旧文本 Profile 类型。 */
    private static final String TEXT_PROFILE = "llm";
    /** 旧图片 Profile 类型。 */
    private static final String IMAGE_PROFILE = "image";
    /** 候选列表物理分页上限，不加载全空间配置或秘密。 */
    private static final int MAX_PAGE_SIZE = 100;
    /** 旧空间 Profile 尚无供应商数据治理字段，不能宣称已核实。 */
    private static final String UNVERIFIED_DATA_HANDLING = "该自带配置尚未登记供应商的数据保留、训练使用和处理区域规则。";

    private final WorkspaceService workspaceService;
    private final TbWorkspaceModelProfileMapper profileMapper;
    private final ManagedModelPolicyService policyService;
    private final ManagedImageStepQuoteService imageQuoteService;
    private final ManagedModelEndpointClient endpointCatalog;
    private final ObjectMapper objectMapper;
    private final MemberModelService members;

    /** 新任务按成员显式选择预检，缺配置或协议错误均不跨来源重试。 */
    public ModelSelectionPreviewDTO selected(WorkspaceRequestContext context, CreationModelRoleEnum role) {
        requireSelectionContext(context,role);
        return members.personal(context,role) ? workspaceDefault(context,role) : managed(role);
    }

    /**
     * 预检明确空间、角色与模型来源；没有来源选择时使用系统托管默认。
     *
     * @param context 当前空间与真实操作者，需 content.write，不创建默认空间
     * @param role 真实文本/图片模型角色
     * @param requestedSource 显式来源，可省略；错误或缺失配置不触发跨来源回退
     * @param workspaceProfileId 只在 workspace 模式使用的明确 Profile ID
     * @return 非秘密配置状态，不预占额度、不调用模型、不冻结引用
     */
    public ModelSelectionPreviewDTO preview(WorkspaceRequestContext context, CreationModelRoleEnum role,
                                           CreationModelSourceEnum requestedSource, Long workspaceProfileId) {
        requireSelectionContext(context, role);
        var source = requestedSource == null ? CreationModelSourceEnum.MANAGED : requestedSource;
        if (source == CreationModelSourceEnum.MANAGED) {
            if (workspaceProfileId != null) {
                throw new BusinessException(Code.MODEL_SELECTION_INVALID);
            }
            return managed(role);
        }
        if (workspaceProfileId == null || workspaceProfileId <= 0) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        var row = profileMapper.selectForCreation(context.getWorkspaceId(), workspaceProfileId);
        if (row == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        if (!(role.isImage() ? IMAGE_PROFILE : TEXT_PROFILE).equals(row.profileType())) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        return workspace(context.getWorkspaceId(), role, row);
    }

    /**
     * 读取用户在当前空间设置的角色默认模型，不回退系统托管，不读取秘密或调用供应商。
     * @param context 明确空间和操作者
     * @param role 创作需要的文本或图片角色
     * @return 当前默认配置的无秘密预检，未配置返回明确缺口
     */
    public ModelSelectionPreviewDTO workspaceDefault(WorkspaceRequestContext context, CreationModelRoleEnum role) {
        requireSelectionContext(context, role);
        var readiness = profileMapper.selectConfigurationReadiness(context.getWorkspaceId(),
                role.isImage() ? IMAGE_PROFILE : TEXT_PROFILE, role.getValue(), "active");
        if (readiness == null) return new ModelSelectionPreviewDTO(role, CreationModelSourceEnum.WORKSPACE,
                null, null, null, "", "", null, ModelSelectionReasonEnum.DEFAULT_MISSING, "", null, null);
        return preview(context, role, CreationModelSourceEnum.WORKSPACE, readiness.id());
    }

    /**
     * 物理分页读取显式空间的自带模型候选；使用数据库 ID，不复用旧接口的业务配置键。
     *
     * @param context 当前空间与真实操作者，需 content.write
     * @param role 策略、执行或图片角色；文本候选不按旧激活标记自动选中
     * @param page 从 1 开始的页码
     * @param pageSize 每页 1 至 100 条
     * @return 不含端点或秘密的实时配置预检；不获取秘密、不调用模型、不修改配置
     */
    public PageResponseVO<ModelSelectionPreviewDTO> workspaceProfiles(WorkspaceRequestContext context,
            CreationModelRoleEnum role, int page, int pageSize) {
        requireSelectionContext(context, role);
        if (page < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var result = profileMapper.selectCreationPage(new Page<>(page, pageSize), context.getWorkspaceId(),
                role.isImage() ? IMAGE_PROFILE : TEXT_PROFILE);
        return new PageResponseVO<>(result.getRecords().stream()
                .map(row -> workspace(context.getWorkspaceId(), role, row)).toList(), result.getTotal());
    }

    /**
     * 查询当前默认托管生图可报价的画布，不暴露策略细节或自带模型的假执行能力。
     *
     * @param context 明确空间与创作操作者
     * @return 已预检策略与当前执行器交集；配置不就绪时为空
     */
    public List<String> availableManagedImageSizes(WorkspaceRequestContext context) {
        var selection = preview(context, CreationModelRoleEnum.IMAGE, null, null);
        if (selection.reason() != ModelSelectionReasonEnum.CONFIGURED || selection.configurationId() == null) {
            return List.of();
        }
        var policy = policyService.detail(selection.configurationId());
        if (!policy.enabled() || !Objects.equals(policy.configurationHash(), selection.configurationHash())) {
            return List.of();
        }
        return imageQuoteService.availableSizes(policy);
    }

    private void requireSelectionContext(WorkspaceRequestContext context, CreationModelRoleEnum role) {
        if (context == null || role == null) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
    }

    private ModelSelectionPreviewDTO workspace(Long workspaceId, CreationModelRoleEnum role, WorkspaceModelSelectionRefDTO row) {
        var protocol = workspaceProtocol(role, row);
        boolean configured = row.version() != null && row.version() >= 0 && present(row.baseUrl())
                && present(row.model()) && row.keyConfigured()
                && protocol != null && (!protocol.isSecretRequired() || row.secretConfigured());
        var reason = protocol == null ? ModelSelectionReasonEnum.PROTOCOL_UNSUPPORTED
                : configured && placeholderEndpoint(row.baseUrl()) ? ModelSelectionReasonEnum.ENDPOINT_UNAVAILABLE
                : configured ? ModelSelectionReasonEnum.CONFIGURED : ModelSelectionReasonEnum.WORKSPACE_PROFILE_UNAVAILABLE;
        String hash = configurationHash(workspaceId, role, row, protocol);
        return new ModelSelectionPreviewDTO(role, CreationModelSourceEnum.WORKSPACE, row.id(), row.version(), hash,
                row.name() == null ? "" : row.name(), row.model() == null ? "" : row.model(),
                protocol, reason, UNVERIFIED_DATA_HANDLING, null, null);
    }

    private ModelSelectionPreviewDTO managed(CreationModelRoleEnum role) {
        var policy = policyService.selectedDefault(role);
        if (policy == null) {
            return new ModelSelectionPreviewDTO(role, CreationModelSourceEnum.MANAGED, null, null, null, "", "",
                    null, ModelSelectionReasonEnum.DEFAULT_MISSING, "", null, null);
        }
        ModelSelectionReasonEnum reason;
        if (!policy.enabled()) {
            reason = ModelSelectionReasonEnum.POLICY_DISABLED;
        } else if (role.isImage()
                ? !imageQuoteService.supportsPolicy(policy)
                : policy.protocol() != ModelConnectionProtocolEnum.TEXT_OPENAI) {
            reason = ModelSelectionReasonEnum.PROTOCOL_UNSUPPORTED;
        } else if (role.isImage() ? policy.spec().imagePrice() == null : policy.spec().textPrice() == null) {
            reason = ModelSelectionReasonEnum.PRICE_UNAVAILABLE;
        } else {
            reason = ModelSelectionReasonEnum.CONFIGURED;
            try {
                var endpoint = endpointCatalog.describe(policy.spec().endpointRef());
                if (endpoint.protocol() != policy.protocol() || !Objects.equals(endpoint.identityHash(), policy.endpointIdentityHash())) {
                    reason = ModelSelectionReasonEnum.ENDPOINT_CHANGED;
                } else if (!endpoint.credentialConfigured()) {
                    reason = ModelSelectionReasonEnum.ENDPOINT_UNAVAILABLE;
                }
            } catch (BusinessException exception) {
                if (exception.getCodeInt() != Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE.getCode()) {
                    throw exception;
                }
                reason = ModelSelectionReasonEnum.ENDPOINT_UNAVAILABLE;
            }
        }
        return new ModelSelectionPreviewDTO(role, CreationModelSourceEnum.MANAGED, policy.id(), policy.version(),
                policy.configurationHash(), policy.name(), policy.spec().model(), policy.protocol(), reason,
                policy.spec().dataHandlingNotice(), policy.spec().textPrice(), policy.spec().imagePrice());
    }

    /** 仅读取现有配置的协议字段；格式损坏时拒绝推断可用，未知协议不兜底 OpenAI。 */
    private ModelConnectionProtocolEnum workspaceProtocol(CreationModelRoleEnum role, WorkspaceModelSelectionRefDTO row) {
        String provider = row.provider();
        if (role.isImage()) {
            return Arrays.stream(ModelConnectionProtocolEnum.values())
                    .filter(v -> v.isImage() && v.getProvider().equals(provider)).findFirst().orElse(null);
        }
        var meta = JsonPayloads.parseJson(row.metaJson());
        if (meta == null || !meta.isObject()) {
            return null;
        }
        var formatNode = meta.get("api_format");
        if (formatNode != null && !formatNode.isNull() && !formatNode.isTextual()) {
            return null;
        }
        String format = formatNode == null || formatNode.isNull() ? "" : formatNode.textValue();
        String resolved = format.isBlank() ? provider : format;
        return Arrays.stream(ModelConnectionProtocolEnum.values())
                .filter(v -> !v.isImage() && v.getProvider().equals(resolved)).findFirst().orElse(null);
    }

    private String configurationHash(Long workspaceId, CreationModelRoleEnum role,
                                     WorkspaceModelSelectionRefDTO row, ModelConnectionProtocolEnum protocol) {
        try {
            return DigestUtil.sha256Hex(objectMapper.writeValueAsString(new WorkspaceConfigurationIdentity(workspaceId,
                    row.id(), row.version(), role, protocol, row.provider(), row.baseUrl(), row.model())));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
    }

    private boolean present(String value) {
        return value != null && !value.isBlank();
    }

    /** 拒绝明显的文档保留域名，避免把示例地址当成可执行模型配置。 */
    private boolean placeholderEndpoint(String baseUrl) {
        try {
            var host = URI.create(baseUrl).getHost();
            if (host == null) return true;
            var normalizedHost = host.toLowerCase(java.util.Locale.ROOT).replaceFirst("\\.$", "");
            return normalizedHost.equals("invalid") || normalizedHost.endsWith(".invalid")
                    || normalizedHost.equals("example.com") || normalizedHost.endsWith(".example.com")
                    || normalizedHost.equals("example.org") || normalizedHost.endsWith(".example.org")
                    || normalizedHost.equals("example.net") || normalizedHost.endsWith(".example.net");
        } catch (IllegalArgumentException exception) {
            return true;
        }
    }

    /** 自带配置摘要不包含凭据；后续执行需复核 Profile ID/版本及凭据授权。 */
    private record WorkspaceConfigurationIdentity(Long workspaceId, Long profileId, Long version,
            CreationModelRoleEnum role, ModelConnectionProtocolEnum protocol, String provider, String baseUrl, String model) {
    }
}
