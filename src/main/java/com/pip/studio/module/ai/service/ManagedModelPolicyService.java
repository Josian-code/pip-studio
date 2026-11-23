package com.pip.studio.module.ai.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.admin.service.AdminAccessService;
import com.pip.studio.module.ai.entity.TbManagedModelPolicy;
import com.pip.studio.module.ai.mapper.TbManagedModelPolicyMapper;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelSpecDTO;
import com.pip.studio.module.ai.model.form.ManagedModelDefaultForm;
import com.pip.studio.module.ai.model.form.ManagedModelPolicyCreateForm;
import com.pip.studio.module.ai.model.form.ManagedModelPolicyStateForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.external.ai.client.ManagedModelEndpointClient;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;

/** AI Owner 的托管策略控制面；不可变调用条件与启停/默认控制分开，不执行模型。 */
@Service
@RequiredArgsConstructor
public class ManagedModelPolicyService {
    /** 单页最大策略数量。 */
    private static final int MAX_PAGE_SIZE = 100;
    /** 输入校验的单边像素上限，不代表供应商实际规格。 */
    private static final int MAX_IMAGE_DIMENSION = 16384;
    /** 创建幂等的数据库事务锁前缀。 */
    private static final String POLICY_LOCK_PREFIX = "ai:managed-policy:";
    /** 同角色默认切换和启停的事务锁前缀。 */
    private static final String ROLE_LOCK_PREFIX = "ai:managed-role:";
    /** 全局审计资源。 */
    private static final String AUDIT_RESOURCE = "managed_model_policy";
    /** 登记不可变策略审计动作。 */
    private static final String CREATE_ACTION = "ai.managedModel.create";
    /** 独立启停审计动作。 */
    private static final String STATE_ACTION = "ai.managedModel.state";
    /** 默认选择变更审计动作。 */
    private static final String DEFAULT_ACTION = "ai.managedModel.default";

    private final TbManagedModelPolicyMapper mapper;
    private final AdminAccessService adminAccessService;
    private final AuditLogService auditLogService;
    private final ManagedModelEndpointClient endpointCatalog;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /**
     * 管理员分页查询托管模型版本，只读取数据库，不获取秘密或验证供应商。
     *
     * @param actor 认证的管理员身份
     * @param role 可选模型角色
     * @param page 页码，从 1 开始
     * @param size 每页 1 至 100 条
     * @return 不可变条件和当前控制版本
     */
    public PageResponseVO<ManagedModelPolicySnapshotDTO> page(CurrentUserIdentity actor, CreationModelRoleEnum role, int page, int size) {
        adminAccessService.requireAdmin(actor);
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var result = mapper.selectPage(new Page<>(page, size), Wrappers.<TbManagedModelPolicy>lambdaQuery()
                .eq(role != null, TbManagedModelPolicy::getRole, role == null ? null : role.getValue())
                .orderByDesc(TbManagedModelPolicy::getCreateTime, TbManagedModelPolicy::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(this::snapshot).toList(), result.getTotal());
    }

    /**
     * 按不可变 ID 读取无秘密全局策略，供 AI Owner 和创建输入引用。
     *
     * @param policyId 明确策略 ID
     * @return 包含实时启停状态的策略；不是执行许可
     */
    public ManagedModelPolicySnapshotDTO detail(Long policyId) {
        return snapshot(requireRow(policyId));
    }

    /**
     * 读取明确角色当前默认；停用仍返回该策略，不自动选择第二个候选。
     *
     * @param role 模型角色
     * @return 当前默认；尚未登记时为空
     */
    public ManagedModelPolicySnapshotDTO selectedDefault(CreationModelRoleEnum role) {
        if (role == null) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        var row = defaultRow(role);
        return row == null ? null : snapshot(row);
    }

    /**
     * 登记不可变策略版本，默认停用；相同键相同内容幂等，不能覆写已登记条件。
     *
     * @param actor 认证管理员
     * @param form 不含秘密的调用条件与永久键
     * @return 新版本或完全相同的既有版本；不激活、不调用模型
     */
    @Transactional(rollbackFor = Exception.class)
    public ManagedModelPolicySnapshotDTO create(CurrentUserIdentity actor, ManagedModelPolicyCreateForm form) {
        adminAccessService.requireAdmin(actor);
        requireForm(form);
        requireSpec(form.role(), form.spec());
        mapper.lockControl(POLICY_LOCK_PREFIX + form.policyKey());
        var existing = mapper.selectOne(Wrappers.<TbManagedModelPolicy>lambdaQuery()
                .eq(TbManagedModelPolicy::getPolicyKey, form.policyKey()));
        if (existing != null) {
            var stored = snapshot(existing);
            if (stored.role() != form.role() || !stored.name().equals(form.name().strip())
                    || !stored.spec().equals(form.spec())) {
                throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
            }
            return stored;
        }
        if (form.role().isImage() && form.spec().imagePrice() == null) {
            throw new BusinessException(Code.MODEL_PRICE_UNAVAILABLE);
        }
        var endpoint = endpointCatalog.describe(form.spec().endpointRef());
        if (endpoint.protocol().isImage() != form.role().isImage()
                || (form.spec().textPrice() != null && endpoint.protocol() != ModelConnectionProtocolEnum.TEXT_OPENAI)) {
            throw new BusinessException(Code.MODEL_POLICY_INVALID);
        }
        var row = new TbManagedModelPolicy();
        row.setPolicyKey(form.policyKey());
        row.setName(form.name().strip());
        row.setRole(form.role().getValue());
        row.setProtocol(endpoint.protocol().getValue());
        row.setSpecJson(json(form.spec()));
        row.setEndpointIdentityHash(endpoint.identityHash());
        row.setConfigurationHash(hash(form.role(), endpoint.protocol(), endpoint.identityHash(), form.spec()));
        row.setEnabled(false);
        row.setSelectedDefault(false);
        row.setVersion(0L);
        row.setCreateUserId(actor.userId());
        row.setUpdateUserId(actor.userId());
        requireUpdated(mapper.insert(row));
        audit(actor, row, CREATE_ACTION);
        return snapshot(row);
    }

    /**
     * 管理员 CAS 启停；停用不清除默认、不删除历史条件，启用只验证本地配置。
     *
     * @param actor 认证管理员
     * @param form 明确策略、期望版本与目标启停状态
     * @return 当前控制快照，不代表预算与线上生成就绪
     */
    @Transactional(rollbackFor = Exception.class)
    public ManagedModelPolicySnapshotDTO setEnabled(CurrentUserIdentity actor, ManagedModelPolicyStateForm form) {
        adminAccessService.requireAdmin(actor);
        requireForm(form);
        var reference = snapshot(requireRow(form.policyId()));
        mapper.lockControl(ROLE_LOCK_PREFIX + reference.role().getValue());
        var row = requireRow(form.policyId());
        requireVersion(row, form.expectedVersion());
        if (form.enabled()) {
            requireEndpointReady(snapshot(row));
        }
        if (Objects.equals(row.getEnabled(), form.enabled())) {
            return snapshot(row);
        }
        row.setEnabled(form.enabled());
        updateControl(actor, row);
        audit(actor, row, STATE_ACTION);
        return snapshot(row);
    }

    /**
     * 原子切换或清除角色默认，复查原默认及新目标 CAS；不会隐式启用策略。
     *
     * @param actor 认证管理员
     * @param form 原默认、原版本和新目标；空目标明确清除
     * @return 新默认，清除后为空；不影响已冻结的其他策略引用
     */
    @Transactional(rollbackFor = Exception.class)
    public ManagedModelPolicySnapshotDTO selectDefault(CurrentUserIdentity actor, ManagedModelDefaultForm form) {
        adminAccessService.requireAdmin(actor);
        requireForm(form);
        if ((form.policyId() == null) != (form.expectedVersion() == null)
                || (form.expectedDefaultId() == null) != (form.expectedDefaultVersion() == null)) {
            throw new BusinessException(Code.MODEL_POLICY_INVALID);
        }
        mapper.lockControl(ROLE_LOCK_PREFIX + form.role().getValue());
        var old = defaultRow(form.role());
        if (!Objects.equals(old == null ? null : old.getId(), form.expectedDefaultId())
                || !Objects.equals(old == null ? null : old.getVersion(), form.expectedDefaultVersion())) {
            throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        }
        var target = form.policyId() == null ? null : requireRow(form.policyId());
        if (target != null) {
            requireVersion(target, form.expectedVersion());
            if (!form.role().getValue().equals(target.getRole()) || !Boolean.TRUE.equals(target.getEnabled())) {
                throw new BusinessException(Code.MODEL_POLICY_INVALID);
            }
            requireEndpointReady(snapshot(target));
            if (old != null && old.getId().equals(target.getId())) {
                return snapshot(target);
            }
        }
        if (old != null) {
            old.setSelectedDefault(false);
            updateControl(actor, old);
            audit(actor, old, DEFAULT_ACTION);
        }
        if (target == null) {
            return null;
        }
        target.setSelectedDefault(true);
        updateControl(actor, target);
        audit(actor, target, DEFAULT_ACTION);
        return snapshot(target);
    }

    private TbManagedModelPolicy defaultRow(CreationModelRoleEnum role) {
        return mapper.selectOne(Wrappers.<TbManagedModelPolicy>lambdaQuery()
                .eq(TbManagedModelPolicy::getRole, role.getValue()).eq(TbManagedModelPolicy::getSelectedDefault, true));
    }

    /** One administrator choice, two role-bound immutable policies used by existing workers. */
    @Transactional(rollbackFor = Exception.class)
    public void selectTextDefault(CurrentUserIdentity actor, ManagedModelDefaultForm choice, Long strategyId, Long strategyVersion) {
        if (choice.role() != CreationModelRoleEnum.EXECUTOR) throw new BusinessException(Code.MODEL_POLICY_INVALID);
        var selected = selectDefault(actor, choice);
        ManagedModelPolicySnapshotDTO planning = null;
        if (selected != null) {
            planning = create(actor, new ManagedModelPolicyCreateForm("text-planning." + selected.id(), selected.name(),
                    CreationModelRoleEnum.STRATEGY, selected.spec()));
            if (!planning.enabled()) {
                boolean updatingCurrent = planning.id().equals(strategyId);
                if (updatingCurrent && !Objects.equals(planning.version(), strategyVersion)) throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
                planning = setEnabled(actor, new ManagedModelPolicyStateForm(planning.id(), planning.version(), true));
                if (updatingCurrent) strategyVersion = planning.version();
            }
        }
        selectDefault(actor, new ManagedModelDefaultForm(CreationModelRoleEnum.STRATEGY, strategyId, strategyVersion,
                planning == null ? null : planning.id(), planning == null ? null : planning.version()));
    }

    private TbManagedModelPolicy requireRow(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(Code.MODEL_POLICY_NOT_FOUND);
        }
        var row = mapper.selectById(id);
        if (row == null) {
            throw new BusinessException(Code.MODEL_POLICY_NOT_FOUND);
        }
        return row;
    }

    private void requireEndpointReady(ManagedModelPolicySnapshotDTO policy) {
        var endpoint = endpointCatalog.describe(policy.spec().endpointRef());
        if (!endpoint.credentialConfigured() || endpoint.protocol() != policy.protocol()
                || !Objects.equals(endpoint.identityHash(), policy.endpointIdentityHash())) {
            throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
        }
    }

    private void updateControl(CurrentUserIdentity actor, TbManagedModelPolicy row) {
        requireVersion(row, row.getVersion());
        row.setUpdateUserId(actor.userId());
        requireUpdated(mapper.updateControl(row, row.getVersion()));
        row.setVersion(row.getVersion() + 1);
    }

    private void requireVersion(TbManagedModelPolicy row, Long version) {
        if (row.getVersion() == null || row.getVersion() < 0 || row.getVersion() == Long.MAX_VALUE
                || !row.getVersion().equals(version)) {
            throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        }
    }

    private void requireUpdated(int affected) {
        if (affected != 1) {
            throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        }
    }

    private void requireForm(Object form) {
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.MODEL_POLICY_INVALID);
        }
    }

    /** 结构约束不是实际供应商规格证明；文本和图片的条件不能交叉冒用。 */
    private void requireSpec(CreationModelRoleEnum role, ManagedModelSpecDTO spec) {
        requireForm(spec);
        if (role == null || !spec.model().matches("[A-Za-z0-9][A-Za-z0-9._:/-]{0,254}")
                || (role.isImage() ? spec.maxOutputTokens() != null || spec.imageSizes().isEmpty()
                    : spec.maxOutputTokens() == null || !spec.imageSizes().isEmpty())
                || new HashSet<>(spec.imageSizes()).size() != spec.imageSizes().size()) {
            throw new BusinessException(Code.MODEL_POLICY_INVALID);
        }
        for (String size : spec.imageSizes()) {
            String[] parts = size.split("x");
            if (Integer.parseInt(parts[0]) > MAX_IMAGE_DIMENSION || Integer.parseInt(parts[1]) > MAX_IMAGE_DIMENSION) {
                throw new BusinessException(Code.MODEL_POLICY_INVALID);
            }
        }
        var price = spec.textPrice();
        if (price != null && (role.isImage()
                || new HashSet<>(price.responseModels()).size() != price.responseModels().size()
                || (price.inputUnitsPerMillion().signum() == 0 && price.outputUnitsPerMillion().signum() == 0)
                || (price.cachedInputUnitsPerMillion() != null
                    && price.cachedInputUnitsPerMillion().compareTo(price.inputUnitsPerMillion()) > 0))) {
            throw new BusinessException(Code.MODEL_POLICY_INVALID);
        }
        if (spec.imagePrice() != null && !role.isImage()) {
            throw new BusinessException(Code.MODEL_POLICY_INVALID);
        }
    }

    /** 严格读取已登记条件并回算摘要，拒绝损坏或被原位改写的策略。 */
    private ManagedModelPolicySnapshotDTO snapshot(TbManagedModelPolicy row) {
        try {
            var role = Arrays.stream(CreationModelRoleEnum.values()).filter(v -> v.getValue().equals(row.getRole()))
                    .findFirst().orElseThrow(() -> new BusinessException(Code.MODEL_POLICY_INVALID));
            var protocol = Arrays.stream(ModelConnectionProtocolEnum.values()).filter(v -> v.getValue().equals(row.getProtocol()))
                    .findFirst().orElseThrow(() -> new BusinessException(Code.MODEL_POLICY_INVALID));
            ManagedModelSpecDTO spec = objectMapper.readerFor(ManagedModelSpecDTO.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(row.getSpecJson());
            requireSpec(role, spec);
            if (row.getEnabled() == null || row.getSelectedDefault() == null || row.getVersion() == null
                    || row.getVersion() < 0 || role.isImage() != protocol.isImage()
                    || (spec.textPrice() != null && protocol != ModelConnectionProtocolEnum.TEXT_OPENAI)
                    || row.getEndpointIdentityHash() == null || !row.getEndpointIdentityHash().matches("[a-f0-9]{64}")
                    || !hash(role, protocol, row.getEndpointIdentityHash(), spec).equals(row.getConfigurationHash())) {
                throw new BusinessException(Code.MODEL_POLICY_INVALID);
            }
            return new ManagedModelPolicySnapshotDTO(row.getId(), row.getPolicyKey(), row.getName(), role,
                    protocol, spec, row.getEndpointIdentityHash(), row.getConfigurationHash(),
                    row.getEnabled(), row.getSelectedDefault(), row.getVersion());
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.MODEL_POLICY_INVALID);
        }
    }

    private String hash(CreationModelRoleEnum role, ModelConnectionProtocolEnum protocol, String endpointHash, ManagedModelSpecDTO spec) {
        return DigestUtil.sha256Hex(json(new ConfigurationIdentity(role, protocol, endpointHash, spec)));
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.MODEL_POLICY_INVALID);
        }
    }

    private void audit(CurrentUserIdentity actor, TbManagedModelPolicy row, String action) {
        auditLogService.recordSystemAction(actor.userId(), AUDIT_RESOURCE, row.getId(), action, "",
                row.getVersion().toString(), "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("policyKey", row.getPolicyKey()).put("role", row.getRole())
                        .put("enabled", row.getEnabled()).put("selectedDefault", row.getSelectedDefault()));
    }

    /** 摘要固定结构；控制开关、展示名和秘密不改变模型条件摘要。 */
    private record ConfigurationIdentity(CreationModelRoleEnum role, ModelConnectionProtocolEnum protocol,
            String endpointIdentityHash, ManagedModelSpecDTO spec) {
    }
}
