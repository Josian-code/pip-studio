package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformMediaPolicy;
import com.pip.studio.module.account.entity.TbPlatformRuleBundle;
import com.pip.studio.module.account.mapper.TbPlatformMediaPolicyMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.model.dto.PlatformMediaPolicyDTO;
import com.pip.studio.module.account.model.form.PlatformMediaPolicySaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RESOURCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 平台场景媒体策略后台 Owner；策略不直接执行转码，只描述可审计边界。 */
@Service
@RequiredArgsConstructor
public class PlatformMediaPolicyAdminService {
    private static final int MAX_PAGE_SIZE = 100;
    private static final String ACTIVE = "active";
    private static final String DRAFT = "draft";
    private static final String RETIRED = "retired";
    private final TbPlatformMediaPolicyMapper mapper;
    private final TbPlatformRuleBundleMapper rules;
    private final SocialPlatformCatalogService catalogService;
    private final AdminPermissionService permissions;
    private final AuditLogService audit;
    private final Validator validator;
    private final PlatformMediaPolicySchemaService schemaService;

    /** 分页读取场景媒体策略。 */
    public PageResponseVO<PlatformMediaPolicyDTO> page(CurrentUserIdentity actor, String sceneKey, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (sceneKey == null || sceneKey.isBlank() || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        catalogService.scene(sceneKey);
        var result = mapper.selectPage(new Page<>(page, size), Wrappers.<TbPlatformMediaPolicy>lambdaQuery()
                .eq(TbPlatformMediaPolicy::getSceneKey, sceneKey)
                .orderByAsc(TbPlatformMediaPolicy::getRole)
                .orderByDesc(TbPlatformMediaPolicy::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(this::toDto).toList(), result.getTotal());
    }

    /** 新增或 CAS 修改媒体策略；不允许空角色、反向范围或非法 JSON。 */
    @Transactional(rollbackFor = Exception.class)
    public PlatformMediaPolicyDTO save(CurrentUserIdentity actor, PlatformMediaPolicySaveForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RESOURCE_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (!ACTIVE.equals(form.status()) && !DRAFT.equals(form.status()) && !RETIRED.equals(form.status())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "媒体策略状态必须是 active、draft 或 retired");
        }
        var scene = catalogService.scene(form.sceneKey());
        requireRange(form.minCount(), form.maxCount(), "媒体数量范围无效");
        requireRange(form.minWidthPx(), form.maxWidthPx(), "媒体宽度范围无效");
        requireRange(form.minHeightPx(), form.maxHeightPx(), "媒体高度范围无效");
        requireRange(form.minDurationMs(), form.maxDurationMs(), "媒体时长范围无效");
        requireRange(form.minBitrateKbps(), form.maxBitrateKbps(), "媒体码率范围无效");
        requireJsonArray(form.mimeTypesJson(), "MIME 类型");
        requireJsonArrayOrObject(form.containerTypesJson(), "容器类型");
        requireJsonArrayOrObject(form.codecsJson(), "编码类型");
        if (scene.contentType() != null && !scene.contentType().isBlank()
                && !scene.contentType().equals("video") && !scene.contentType().equals("audio")
                && (form.minDurationMs() != null || form.maxDurationMs() != null
                || form.minBitrateKbps() != null || form.maxBitrateKbps() != null)) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID,
                    "图文或图片场景不能配置音视频时长、码率限制");
        }
        String acquisitionMode = schemaService.normalizeAcquisitionMode(form.acquisitionMode());
        String processingPolicy = schemaService.normalizeProcessingPolicy(form.processingPolicyJson());
        String rightsPolicy = schemaService.normalizeRightsPolicy(form.rightsPolicyJson());
        TbPlatformMediaPolicy row = form.policyId() == null ? new TbPlatformMediaPolicy() : mapper.selectById(form.policyId());
        if (form.policyId() != null && row == null) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_FOUND, "媒体策略不存在");
        }
        if (row.getId() != null && !form.sceneKey().equals(row.getSceneKey())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "媒体策略不属于当前场景");
        }
        if (form.ruleBundleId() != null) {
            TbPlatformRuleBundle rule = rules.selectById(form.ruleBundleId());
            if (rule == null || !form.sceneKey().equals(rule.getSceneKey())) {
                throw new BusinessException(Code.PLATFORM_RULE_INVALID, "媒体策略引用的规则版本不属于当前场景");
            }
        }
        boolean creating = row.getId() == null;
        if (!creating && (form.expectedVersion() == null || !form.expectedVersion().equals(row.getVersion()))) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        if (!creating && row.getRuleBundleId() != null) {
            TbPlatformRuleBundle boundRule = rules.selectById(row.getRuleBundleId());
            if (boundRule == null || !com.pip.studio.common.enums.PlatformRuleStatusEnum.DRAFT.getValue()
                    .equals(boundRule.getStatus())) {
                throw new BusinessException(Code.PLATFORM_RULE_IMMUTABLE,
                        "已绑定非草稿规则的媒体策略不可原地修改，请随新规则版本追加");
            }
        }
        if (!creating && ACTIVE.equals(row.getStatus()) && semanticChanged(row, form, acquisitionMode,
                processingPolicy, rightsPolicy)) {
            throw new BusinessException(Code.PLATFORM_RULE_IMMUTABLE,
                    "已生效媒体策略不可原地修改，请追加新策略并重新治理");
        }
        if (creating) {
            row.setSceneKey(form.sceneKey().strip());
            row.setCreateUserId(actor.userId());
            row.setVersion(0L);
        }
        row.setRuleBundleId(form.ruleBundleId());
        row.setRole(form.role().strip());
        row.setMimeTypesJson(JsonPayloads.parseJson(form.mimeTypesJson()).toString());
        row.setContainerTypesJson(normalizeJson(form.containerTypesJson(), "[]"));
        row.setCodecsJson(normalizeJson(form.codecsJson(), "[]"));
        row.setMinCount(form.minCount() == null ? 0 : form.minCount());
        row.setMaxCount(form.maxCount() == null ? 1 : form.maxCount());
        row.setMaxBytes(form.maxBytes());
        row.setMinWidthPx(form.minWidthPx());
        row.setMaxWidthPx(form.maxWidthPx());
        row.setMinHeightPx(form.minHeightPx());
        row.setMaxHeightPx(form.maxHeightPx());
        row.setMinDurationMs(form.minDurationMs());
        row.setMaxDurationMs(form.maxDurationMs());
        row.setMinBitrateKbps(form.minBitrateKbps());
        row.setMaxBitrateKbps(form.maxBitrateKbps());
        row.setAcquisitionMode(acquisitionMode);
        row.setProcessingPolicyJson(processingPolicy);
        row.setRightsPolicyJson(rightsPolicy);
        row.setStatus(form.status().strip());
        row.setUpdateUserId(actor.userId());
        int affected = creating ? mapper.insert(row) : mapper.updateById(row);
        if (affected != 1) throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        audit.recordSystemAction(actor.userId(), "platform_media_policy", row.getId(),
                "socialPlatform.mediaPolicy.save", creating ? "missing" : "existing", row.getStatus(),
                "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("sceneKey", row.getSceneKey()).put("role", row.getRole())
                        .put("reason", form.reason()));
        return toDto(row);
    }

    private PlatformMediaPolicyDTO toDto(TbPlatformMediaPolicy row) {
        return new PlatformMediaPolicyDTO(row.getId(), row.getSceneKey(), row.getRuleBundleId(), row.getRole(),
                row.getMimeTypesJson(), row.getContainerTypesJson(), row.getCodecsJson(), row.getMinCount(),
                row.getMaxCount(), row.getMaxBytes(), row.getMinWidthPx(), row.getMaxWidthPx(),
                row.getMinHeightPx(), row.getMaxHeightPx(), row.getMinDurationMs(), row.getMaxDurationMs(),
                row.getMinBitrateKbps(), row.getMaxBitrateKbps(), row.getAcquisitionMode(),
                row.getProcessingPolicyJson(), row.getRightsPolicyJson(), row.getStatus(), row.getVersion());
    }

    private void requireJsonArray(String value, String label) {
        var node = JsonPayloads.parseJson(value);
        if (node == null || !node.isArray() || node.isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, label + "必须是非空 JSON 数组");
        }
    }

    private void requireJsonArrayOrObject(String value, String label) {
        if (value == null || value.isBlank()) return;
        var node = JsonPayloads.parseJson(value);
        if (node == null || !(node.isArray() || node.isObject())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, label + "必须是 JSON 数组或对象");
        }
    }

    private String normalizeJson(String value, String fallback) {
        if (value == null || value.isBlank()) return fallback;
        return JsonPayloads.parseJson(value).toString();
    }

    private void requireRange(Number min, Number max, String message) {
        if (min != null && max != null && min.doubleValue() > max.doubleValue()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, message);
        }
    }

    private boolean semanticChanged(TbPlatformMediaPolicy row, PlatformMediaPolicySaveForm form,
            String acquisitionMode, String processingPolicy, String rightsPolicy) {
        return !java.util.Objects.equals(row.getRuleBundleId(), form.ruleBundleId())
                || !row.getRole().equals(form.role().strip())
                || !jsonEquals(row.getMimeTypesJson(), form.mimeTypesJson())
                || !jsonEquals(row.getContainerTypesJson(), form.containerTypesJson())
                || !jsonEquals(row.getCodecsJson(), form.codecsJson())
                || !java.util.Objects.equals(row.getMinCount(), form.minCount() == null ? 0 : form.minCount())
                || !java.util.Objects.equals(row.getMaxCount(), form.maxCount() == null ? 1 : form.maxCount())
                || !java.util.Objects.equals(row.getMaxBytes(), form.maxBytes())
                || !java.util.Objects.equals(row.getMinWidthPx(), form.minWidthPx())
                || !java.util.Objects.equals(row.getMaxWidthPx(), form.maxWidthPx())
                || !java.util.Objects.equals(row.getMinHeightPx(), form.minHeightPx())
                || !java.util.Objects.equals(row.getMaxHeightPx(), form.maxHeightPx())
                || !java.util.Objects.equals(row.getMinDurationMs(), form.minDurationMs())
                || !java.util.Objects.equals(row.getMaxDurationMs(), form.maxDurationMs())
                || !java.util.Objects.equals(row.getMinBitrateKbps(), form.minBitrateKbps())
                || !java.util.Objects.equals(row.getMaxBitrateKbps(), form.maxBitrateKbps())
                || !java.util.Objects.equals(row.getAcquisitionMode(), acquisitionMode)
                || !jsonEquals(row.getProcessingPolicyJson(), processingPolicy)
                || !jsonEquals(row.getRightsPolicyJson(), rightsPolicy);
    }

    private boolean jsonEquals(String left, String right) {
        if (left == null || left.isBlank()) return right == null || right.isBlank();
        if (right == null || right.isBlank()) return false;
        var leftNode = JsonPayloads.parseJson(left);
        var rightNode = JsonPayloads.parseJson(right);
        return leftNode != null && rightNode != null && leftNode.equals(rightNode);
    }
}
