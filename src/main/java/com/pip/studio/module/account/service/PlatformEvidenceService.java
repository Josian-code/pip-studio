package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformEvidenceTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformEvidence;
import com.pip.studio.module.account.mapper.TbPlatformEvidenceMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.model.dto.PlatformEvidenceRefDTO;
import com.pip.studio.module.account.model.form.PlatformEvidenceSaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_EVIDENCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 规则资料证据 Owner。真实联调结果须来自后续验证任务，不从人工描述推断。 */
@Service
@RequiredArgsConstructor
public class PlatformEvidenceService {
    /** 证据事务超时，单位秒，包含授权/场景/规则锁等待。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** 管理端证据物理分页最大容量。 */
    private static final int MAX_PAGE_SIZE = 50;
    private final TbPlatformEvidenceMapper evidenceMapper;
    private final TbPlatformSceneMapper sceneMapper;
    private final SocialPlatformCatalogService catalogService;
    private final PlatformRuleService ruleService;
    private final AdminPermissionService adminPermissions;
    private final AuditLogService auditLogService;
    private final Validator validator;

    /**
     * 管理员追加一条资料证据；绑定当前规则摘要，后续修改草稿不能冒用旧证据。
     *
     * @param actor 服务端认证管理员
     * @param form 资料、范围和实际查阅时间
     * @return 只读证据引用；不会修改任何规则状态
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformEvidenceRefDTO append(CurrentUserIdentity actor, PlatformEvidenceSaveForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_EVIDENCE_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var scene = sceneMapper.lockBySceneKey(form.sceneKey());
        if (scene == null) {
            throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
        }
        if (!Objects.equals(scene.getVersion(), form.expectedSceneVersion())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        validateReference(form.sourceType(), form.sourceReference());
        TbPlatformEvidence row = new TbPlatformEvidence();
        if (form.ruleBundleId() != null) {
            var rule = ruleService.lockEvidenceRule(form.ruleBundleId());
            if (!rule.sceneKey().equals(form.sceneKey())) {
                throw new BusinessException(Code.PLATFORM_RULE_NOT_FOUND);
            }
            if (!Objects.equals(form.expectedRuleVersion(), rule.version())
                    || !Objects.equals(form.expectedRuleHash(), rule.ruleHash())) {
                throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
            }
            row.setRuleBundleId(rule.ruleBundleId());
            row.setRuleHash(rule.ruleHash());
        } else if (form.expectedRuleVersion() != null || form.expectedRuleHash() != null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        row.setSceneKey(form.sceneKey());
        row.setSourceType(form.sourceType().getValue());
        row.setSourceReference(form.sourceReference());
        row.setObservedAt(LocalDateTime.ofInstant(form.observedAt(), ZoneOffset.UTC));
        if (form.reviewDueAt() != null) {
            if (form.reviewDueAt().isBefore(form.observedAt())) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED, "复查时间不能早于查阅时间");
            }
            row.setReviewDueAt(LocalDateTime.ofInstant(form.reviewDueAt(), ZoneOffset.UTC));
        }
        row.setSummary(form.summary().strip());
        row.setConflicts(form.conflicts() == null ? "" : form.conflicts().strip());
        row.setCreateUserId(actor.userId());
        if (evidenceMapper.insert(row) != 1) {
            throw new BusinessException(Code.DB_EXCEPTION);
        }
        auditLogService.recordSystemAction(actor.userId(), "platform_evidence", row.getId(),
                "socialPlatform.evidence.append", "missing", "recorded", "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("sceneKey", row.getSceneKey()).put("sourceType", row.getSourceType())
                        .put("ruleHash", row.getRuleHash()).put("sceneVersion", form.expectedSceneVersion())
                        .put("ruleVersion", form.expectedRuleVersion()).put("reason", form.reason()));
        return ref(row);
    }

    /**
     * 管理员物理分页查询同场景资料，不查询任何租户账号或凭据。
     *
     * @param actor 服务端认证管理员
     * @param sceneKey 场景键
     * @param page 从 1 开始的页码
     * @param size 每页数量
     * @return 证据快照与总数
     */
    public PageResponseVO<PlatformEvidenceRefDTO> page(CurrentUserIdentity actor, String sceneKey, int page, int size) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        catalogService.scene(sceneKey);
        var rows = evidenceMapper.selectPage(new Page<>(page, size), Wrappers.<TbPlatformEvidence>lambdaQuery()
                .eq(TbPlatformEvidence::getSceneKey, sceneKey).orderByDesc(TbPlatformEvidence::getId));
        return new PageResponseVO<>(rows.getRecords().stream().map(this::ref).toList(), rows.getTotal());
    }

    /**
     * 校验资料引用语法，供证据登记与配置清单共用；不访问地址、不证明来源可信。
     *
     * @param type 资料类型
     * @param reference 不带秘密或参数的地址/源码路径
     */
    public void validateReference(PlatformEvidenceTypeEnum type, String reference) {
        if (type == null || reference == null || reference.isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (type == PlatformEvidenceTypeEnum.SOURCE_CODE) {
            if (!reference.matches("(src/|sql/)[a-zA-Z0-9_./-]+") || reference.contains("..")) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED, "源码证据须使用仓库内相对路径");
            }
            return;
        }
        try {
            URI uri = URI.create(reference);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException e) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "资料地址必须为不带凭据或参数的 HTTPS 地址");
        }
    }

    private PlatformEvidenceRefDTO ref(TbPlatformEvidence row) {
        return new PlatformEvidenceRefDTO(row.getId(), row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(),
                row.getSourceType(), row.getSourceReference(), row.getObservedAt().toInstant(ZoneOffset.UTC),
                row.getSummary(), row.getConflicts(),
                row.getReviewDueAt() == null ? null : row.getReviewDueAt().toInstant(ZoneOffset.UTC));
    }
}
