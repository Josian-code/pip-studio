package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformRuleBundle;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.model.dto.PlatformRuleCompilationDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.account.model.form.PlatformRuleSaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.util.Objects;

import static com.pip.studio.common.enums.PlatformRuleStatusEnum.DRAFT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 平台规则版本 Owner。结构校验、草稿保存和上线生效是不同动作。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleService {
    /** 同步草稿事务超时，单位秒，避免长期占用授权/规则锁。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** 规则管理最大页容量，避免一次加载全平台完整 Schema。 */
    private static final int MAX_PAGE_SIZE = 50;
    private final TbPlatformRuleBundleMapper ruleMapper;
    private final TbPlatformSceneMapper sceneMapper;
    private final PlatformRuleValidationService validationService;
    private final AdminPermissionService adminPermissions;
    private final AuditLogService auditLogService;
    private final Validator validator;

    /**
     * 读取可追溯规则；复查结构、摘要和冗余查询列，不把损坏配置静默降级为微信。
     *
     * @param ruleBundleId 规则版本 ID
     * @return 独立规则快照；不包含生效或账号可提交承诺
     */
    public PlatformSceneRuleRefDTO rule(Long ruleBundleId) {
        TbPlatformRuleBundle row = ruleBundleId == null ? null : ruleMapper.selectById(ruleBundleId);
        if (row == null) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_FOUND);
        }
        return checkedRef(row);
    }

    /**
     * 在 Owner 调用方事务中锁定规则供证据引用；不允许无事务的瞬时锁充当并发保护。
     *
     * @param ruleBundleId 明确规则 ID
     * @return 校验后的规则快照，共享锁由外层证据事务持有
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public PlatformSceneRuleRefDTO lockEvidenceRule(Long ruleBundleId) {
        var row = ruleBundleId == null ? null : ruleMapper.lockEvidenceRule(ruleBundleId);
        if (row == null) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_FOUND);
        }
        return checkedRef(row);
    }

    /**
     * 管理员物理分页读取同一场景的规则版本；读取不会更新验证状态。
     *
     * @param actor 服务端认证的管理员
     * @param sceneKey 稳定场景标识
     * @param page 从 1 开始的页码
     * @param size 每页 1 至 50 条
     * @return 版本快照与总数
     */
    public PageResponseVO<PlatformSceneRuleRefDTO> page(CurrentUserIdentity actor, String sceneKey, int page, int size) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        if (sceneKey == null || sceneKey.isBlank() || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var rows = ruleMapper.selectPage(new Page<>(page, size), Wrappers.<TbPlatformRuleBundle>lambdaQuery()
                .eq(TbPlatformRuleBundle::getSceneKey, sceneKey)
                .orderByDesc(TbPlatformRuleBundle::getVersionNo));
        return new PageResponseVO<>(rows.getRecords().stream().map(this::checkedRef).toList(), rows.getTotal());
    }

    /**
     * 管理员创建新草稿版本或 CAS 修改已有草稿；不会更新场景的生效指针。
     * 新版本分配与写入在同一事务中，跨实例由场景行锁串行化。
     *
     * @param actor 服务端认证的管理员
     * @param form 场景、草稿与期望版本；没有规则 ID 时创建新版本
     * @return 保存的草稿快照；结构校验通过不表示真实联调通过
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformSceneRuleRefDTO saveDraft(CurrentUserIdentity actor, PlatformRuleSaveForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        PlatformRuleCompilationDTO compiled = validationService.compile(form.spec());
        TbPlatformRuleBundle row;
        String beforeHash = null;
        if (form.ruleBundleId() == null) {
            if (form.expectedVersion() != null) {
                throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
            }
            TbPlatformScene scene = sceneMapper.lockBySceneKey(form.sceneKey());
            if (scene == null) {
                throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
            }
            if (form.expectedSceneVersion() == null || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())) {
                throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
            }
            if (scene.getNextVersionNo() == null || scene.getNextVersionNo() < 1
                    || scene.getNextVersionNo() == Integer.MAX_VALUE) {
                throw new BusinessException(Code.PLATFORM_RULE_INVALID, "场景规则版本计数无效");
            }
            row = new TbPlatformRuleBundle();
            row.setSceneKey(scene.getSceneKey());
            row.setVersionNo(scene.getNextVersionNo());
            row.setVersion(0L);
            row.setStatus(DRAFT.getValue());
            row.setCreateUserId(actor.userId());
            apply(row, compiled, actor.userId());
            scene.setNextVersionNo(scene.getNextVersionNo() + 1);
            scene.setUpdateUserId(actor.userId());
            requireUpdated(sceneMapper.updateById(scene));
            try {
                requireUpdated(ruleMapper.insert(row));
            } catch (DuplicateKeyException e) {
                throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
            }
        } else {
            if (form.expectedSceneVersion() != null) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            row = ruleMapper.selectById(form.ruleBundleId());
            if (row == null || !Objects.equals(row.getSceneKey(), form.sceneKey())) {
                throw new BusinessException(Code.PLATFORM_RULE_NOT_FOUND);
            }
            if (!DRAFT.getValue().equals(row.getStatus())) {
                throw new BusinessException(Code.PLATFORM_RULE_IMMUTABLE);
            }
            if (form.expectedVersion() == null || !form.expectedVersion().equals(row.getVersion())) {
                throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
            }
            beforeHash = checkedRef(row).ruleHash();
            apply(row, compiled, actor.userId());
            requireUpdated(ruleMapper.updateDraft(row, form.expectedVersion(), DRAFT.getValue()));
            row.setVersion(form.expectedVersion() + 1);
        }
        auditLogService.recordSystemAction(actor.userId(), "platform_rule_bundle", row.getId(),
                "socialPlatform.rule.saveDraft", form.ruleBundleId() == null ? "missing" : DRAFT.getValue(),
                DRAFT.getValue(), "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("sceneKey", row.getSceneKey())
                        .put("versionNo", row.getVersionNo()).put("ruleHash", row.getRuleHash())
                        .put("beforeRuleHash", beforeHash).put("expectedVersion", form.expectedVersion())
                        .put("expectedSceneVersion", form.expectedSceneVersion())
                        .put("version", row.getVersion()).put("reason", form.reason()));
        return ref(row, compiled);
    }

    private void apply(TbPlatformRuleBundle row, PlatformRuleCompilationDTO compiled, Long operatorId) {
        row.setSchemaVersion(compiled.spec().schemaVersion());
        row.setAdapterKey(compiled.spec().adapterKey());
        row.setRuleJson(compiled.ruleJson());
        row.setRuleHash(compiled.ruleHash());
        row.setUpdateUserId(operatorId);
    }

    private PlatformSceneRuleRefDTO ref(TbPlatformRuleBundle row, PlatformRuleCompilationDTO compiled) {
        return new PlatformSceneRuleRefDTO(row.getId(), row.getSceneKey(), row.getVersionNo(), row.getVersion(),
                row.getStatus(), compiled.ruleHash(), compiled.spec());
    }

    private PlatformSceneRuleRefDTO checkedRef(TbPlatformRuleBundle row) {
        PlatformRuleCompilationDTO compiled = validationService.read(row.getRuleJson());
        if (!Objects.equals(row.getRuleHash(), compiled.ruleHash())
                || !Objects.equals(row.getSchemaVersion(), compiled.spec().schemaVersion())
                || !Objects.equals(row.getAdapterKey(), compiled.spec().adapterKey())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "规则摘要或索引字段不一致");
        }
        return ref(row, compiled);
    }

    private void requireUpdated(int affected) {
        if (affected != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
    }
}
