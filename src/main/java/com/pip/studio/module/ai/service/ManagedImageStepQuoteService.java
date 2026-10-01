package com.pip.studio.module.ai.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.ai.model.dto.ManagedImageStepQuoteDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.external.ai.client.ManagedModelEndpointClient;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallRequestDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.List;
import java.util.Set;

/** AI Owner 的单图冻结报价；只读策略与部署状态，不创建预算、任务或调用模型。 */
@Service
@RequiredArgsConstructor
public class ManagedImageStepQuoteService {
    /** 当前冻结图片步骤的完整调用语义版本；改变请求参数须更新该值。 */
    private static final String GENERATION_CONTRACT = ManagedImageCallRequestDTO.CONTRACT;
    /** 参考图编辑请求与原纯文本生成请求不能共享报价身份。 */
    private static final String REFERENCE_CONTRACT = ManagedImageCallRequestDTO.REFERENCE_CONTRACT;
    /** 本批仅实现托管 OpenAI 图片报价，其他已登记协议不能凭旧客户端自动获得执行资格。 */
    private static final ModelConnectionProtocolEnum SUPPORTED_PROTOCOL = ModelConnectionProtocolEnum.IMAGE_OPENAI;
    /** 当前受控图片发送边界支持的三种基础画布；其他模型自定义尺寸待适配器明确接入。 */
    private static final Set<String> SUPPORTED_SIZES = Set.of("1024x1024", "1536x1024", "1024x1536");
    /** 面向普通用户的稳定画幅顺序；实际可用集合仍与当前策略取交集。 */
    private static final List<String> DISPLAY_SIZES = List.of("1024x1024", "1024x1536", "1536x1024");

    private final ManagedModelPolicyService policyService;
    private final ManagedModelEndpointClient endpointClient;
    private final WorkspaceService workspaceService;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /**
     * 报价一张图片的冻结步骤，不推断模型、规格或免费额度。
     *
     * @param context 当前空间与创作操作者
     * @param input 内容 Owner 明确的提示词、策略引用和规格
     * @return 固定单图额度和原输入摘要；模型发送需另行授权
     */
    public ManagedImageStepQuoteDTO quote(WorkspaceRequestContext context, ManagedImageStepInputDTO input) {
        var policy = executablePolicy(context, input);
        var price = policy.spec().imagePrice();
        return new ManagedImageStepQuoteDTO(hash(input), input.referenceImage() == null
                ? price.quotaUnitsPerImage() : price.referenceQuotaUnitsPerImage());
    }

    /**
     * 在发送前再次验证原策略及部署目标；不选择当前默认，不创建预算或发送请求。
     *
     * @param context 原 Job 所属空间和操作者
     * @param input 已冻结的单图输入
     * @return 原价格、模型、端点和当前开关
     */
    public ManagedModelPolicySnapshotDTO executablePolicy(WorkspaceRequestContext context, ManagedImageStepInputDTO input) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        return requirePolicy(input);
    }

    /**
     * 只回算原图片输入身份，不读取当前默认或秘密；不能以此回算结果代替执行资格。
     *
     * @param input 原冻结步骤输入
     * @return 原步骤摘要
     */
    public String frozenInputHash(ManagedImageStepInputDTO input) {
        requireStructure(input);
        return hash(input);
    }

    /**
     * 只判断当前执行器是否有可用的模型/规格交集；不检查价格、端点或具体创作尺寸。
     *
     * @param policy 已选托管图片策略
     * @return 是否存在当前图片执行器可接收的画布
     */
    public boolean supportsPolicy(ManagedModelPolicySnapshotDTO policy) {
        return policy != null && policy.role() == CreationModelRoleEnum.IMAGE
                && policy.protocol() == SUPPORTED_PROTOCOL && policy.spec() != null
                && "gpt-image-1".equals(policy.spec().model())
                && policy.spec().imageSizes() != null
                && policy.spec().imageSizes().stream().anyMatch(SUPPORTED_SIZES::contains);
    }

    /**
     * 只读列出当前执行器与给定策略共同支持的画布；不检查权限、价格、端点或预算。
     *
     * @param policy 已通过调用方资格预检的托管图片策略
     * @return 稳定顺序的显式画布，不代表平台发布资格
     */
    public List<String> availableSizes(ManagedModelPolicySnapshotDTO policy) {
        if (!supportsPolicy(policy)) {
            return List.of();
        }
        return DISPLAY_SIZES.stream().filter(policy.spec().imageSizes()::contains).toList();
    }

    private ManagedModelPolicySnapshotDTO requirePolicy(ManagedImageStepInputDTO input) {
        requireStructure(input);
        var policy = policyService.detail(input.policyId());
        if (!policy.enabled() || policy.role() != CreationModelRoleEnum.IMAGE
                || !supportsPolicy(policy)
                || !Objects.equals(policy.configurationHash(), input.configurationHash())
                || policy.spec().imagePrice() == null || !policy.spec().imageSizes().contains(input.size())
                || !SUPPORTED_SIZES.contains(input.size())
                || input.referenceImage() != null && (policy.spec().imagePrice().schemaVersion() != 2
                    || policy.spec().imagePrice().referenceQuotaUnitsPerImage() == null)
                || input.prompt().length() > policy.spec().maxInputCharacters()) {
            throw new BusinessException(Code.MODEL_PRICE_UNAVAILABLE);
        }
        var endpoint = endpointClient.describe(policy.spec().endpointRef());
        if (endpoint.protocol() != policy.protocol() || !endpoint.credentialConfigured()
                || !Objects.equals(endpoint.identityHash(), policy.endpointIdentityHash())) {
            throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
        }
        return policy;
    }

    private void requireStructure(ManagedImageStepInputDTO input) {
        if (input == null || !validator.validate(input).isEmpty()
                || input.referenceImage() == null && input.schemaVersion() != 1
                || input.referenceImage() != null && input.schemaVersion() != 2) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
    }

    private String hash(ManagedImageStepInputDTO input) {
        try {
            String contract = input.referenceImage() == null ? GENERATION_CONTRACT : REFERENCE_CONTRACT;
            return DigestUtil.sha256Hex(objectMapper.writeValueAsString(new InvocationIdentity(contract, input)));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.MODEL_METERING_INVALID);
        }
    }

    /** 原冻结语义，后续实际传输参数必须与该契约一致。 */
    private record InvocationIdentity(String contract, ManagedImageStepInputDTO input) {
    }
}
