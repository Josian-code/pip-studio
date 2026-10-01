package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformValidationRun;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.dto.PlatformRuleOfflineCheckDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleOfflineRunDTO;
import com.pip.studio.module.account.model.form.PlatformRuleOfflineRunForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Objects;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 只追加离线验证事实；后续真实联调必须单独取证，不能用此表记录伪造的平台成功。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleOfflineRunService {
    /** 管理员原请求键只接受小写标准 UUID；永久唯一不随删除释放。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    /** 离线记录与未来受控真实验证记录使用不同的固定类型。 */
    private static final String OFFLINE_TYPE = "offline";
    /** 单规则历史使用数据库物理分页，最多每页 50 条。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 短事务最大等待时间，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final TbPlatformValidationRunMapper runMapper;
    private final TbPlatformSceneMapper sceneMapper;
    private final PlatformRuleService ruleService;
    private final PlatformRuleOfflineCheckService checker;
    private final AdminPermissionService permissions;
    private final AuditLogService audit;
    private final Validator validator;
    private final ObjectMapper objectMapper;

    /**
     * 同事务重算并记录明确规则的离线检查；无账号读取或第三方调用，不推进规则状态。
     *
     * @param actor 当前认证管理员，必须具有平台配置维护职责
     * @param form 固定请求 UUID 与合成样例；重复同条件返回原记录
     * @return 不含字段原文的永久回执
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformRuleOfflineRunDTO record(CurrentUserIdentity actor, PlatformRuleOfflineRunForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form.check()));
        var existing = find(actor.userId(), form.requestId());
        if (existing != null) {
            if (!Objects.equals(existing.getInputHash(), inputHash)) {
                throw new BusinessException(Code.PLATFORM_VALIDATION_REQUEST_CONFLICT);
            }
            return ref(existing);
        }
        var input = form.check();
        var scene = sceneMapper.lockBySceneKey(input.sceneKey());
        if (scene == null) {
            throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
        }
        if (!Objects.equals(scene.getVersion(), input.expectedSceneVersion())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var rule = ruleService.lockEvidenceRule(input.ruleBundleId());
        if (!Objects.equals(rule.sceneKey(), input.sceneKey())
                || !Objects.equals(rule.version(), input.expectedRuleVersion())
                || !Objects.equals(rule.ruleHash(), input.expectedRuleHash())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var calculated = checker.check(actor, input);
        var safeSamples = new ArrayList<PlatformRuleOfflineCheckDTO.Sample>();
        for (int index = 0; index < calculated.samples().size(); index++) {
            var value = calculated.samples().get(index);
            safeSamples.add(new PlatformRuleOfflineCheckDTO.Sample("样例 " + (index + 1),
                    value.expectedAccepted(), value.accepted(),
                    value.expectedMediaAccepted(), value.mediaAccepted()));
        }
        var result = new PlatformRuleOfflineCheckDTO(calculated.ruleBundleId(), calculated.sceneVersion(),
                calculated.ruleVersion(), calculated.ruleHash(), calculated.passed(),
                calculated.platformIdentitySupported(), calculated.adapterVersion(),
                calculated.missingCapabilities(), calculated.mediaChecked(), calculated.projectionChecked(),
                java.util.List.copyOf(safeSamples));
        TbPlatformValidationRun row = new TbPlatformValidationRun();
        row.setSceneKey(input.sceneKey());
        row.setRuleBundleId(input.ruleBundleId());
        row.setRuleHash(result.ruleHash());
        row.setRuleVersion(result.ruleVersion());
        row.setSceneVersion(result.sceneVersion());
        row.setRunType(OFFLINE_TYPE);
        row.setAdapterKey(rule.spec().adapterKey());
        row.setAdapterVersion(result.adapterVersion());
        row.setPassed(result.passed());
        row.setRequestId(form.requestId());
        row.setInputHash(inputHash);
        row.setResultJson(JsonPayloads.toJsonString(result));
        row.setCreateUserId(actor.userId());
        try {
            if (runMapper.insert(row) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_REQUEST_CONFLICT,
                    "验证原请求可能已提交，请按原请求键只读查询");
        }
        audit.recordSystemAction(actor.userId(), "platform_validation_run", row.getId(),
                "socialPlatform.rule.recordOfflineRun", "missing", result.passed() ? "passed" : "failed",
                "succeeded", String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("sceneKey", row.getSceneKey()).put("ruleBundleId", row.getRuleBundleId())
                        .put("ruleHash", row.getRuleHash()).put("adapterVersion", row.getAdapterVersion())
                        .put("requestId", row.getRequestId()).put("sampleCount", safeSamples.size()));
        return ref(runMapper.selectById(row.getId()));
    }

    /**
     * 按管理员身份和原请求 UUID 只读恢复记录；不根据当前草稿状态改写历史结论。
     */
    public PlatformRuleOfflineRunDTO byRequest(CurrentUserIdentity actor, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var row = find(actor.userId(), requestId);
        if (row == null) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        return ref(row);
    }

    /**
     * 物理分页列出明确场景/规则的历史离线检查；不查询任何租户验证数据。
     */
    public PageResponseVO<PlatformRuleOfflineRunDTO> page(
            CurrentUserIdentity actor, String sceneKey, Long ruleBundleId, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (sceneKey == null || sceneKey.isBlank() || ruleBundleId == null || ruleBundleId <= 0
                || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var result = runMapper.selectPage(new Page<>(page, size), Wrappers.<TbPlatformValidationRun>lambdaQuery()
                .eq(TbPlatformValidationRun::getSceneKey, sceneKey)
                .eq(TbPlatformValidationRun::getRuleBundleId, ruleBundleId)
                .eq(TbPlatformValidationRun::getRunType, OFFLINE_TYPE)
                .orderByDesc(TbPlatformValidationRun::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(this::ref).toList(), result.getTotal());
    }

    private TbPlatformValidationRun find(Long actorId, String requestId) {
        return runMapper.selectOne(Wrappers.<TbPlatformValidationRun>lambdaQuery()
                .eq(TbPlatformValidationRun::getCreateUserId, actorId)
                .eq(TbPlatformValidationRun::getRequestId, requestId));
    }

    private PlatformRuleOfflineRunDTO ref(TbPlatformValidationRun row) {
        if (row == null || !OFFLINE_TYPE.equals(row.getRunType()) || row.getResultJson() == null) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        try {
            var result = objectMapper.readValue(row.getResultJson(), PlatformRuleOfflineCheckDTO.class);
            if (result == null || !Objects.equals(result.ruleBundleId(), row.getRuleBundleId())
                    || !Objects.equals(result.sceneVersion(), row.getSceneVersion())
                    || !Objects.equals(result.ruleVersion(), row.getRuleVersion())
                    || !Objects.equals(result.ruleHash(), row.getRuleHash())
                    || !Objects.equals(result.adapterVersion(), row.getAdapterVersion())
                    || result.passed() != Boolean.TRUE.equals(row.getPassed())
                    || result.samples() == null || result.samples().stream().anyMatch(Objects::isNull)
                    || result.samples().stream().anyMatch(sample ->
                            (sample.expectedMediaAccepted() == null) != (sample.mediaAccepted() == null)
                                    || result.mediaChecked() != (sample.mediaAccepted() != null))
                    || result.missingCapabilities() == null
                    || row.getRequestId() == null || row.getSceneKey() == null || row.getAdapterKey() == null
                    || row.getCreateTime() == null) {
                throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
            }
            return new PlatformRuleOfflineRunDTO(row.getId(), row.getRequestId(), row.getSceneKey(),
                    row.getAdapterKey(), result, row.getCreateTime());
        } catch (JsonProcessingException e) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
    }
}
