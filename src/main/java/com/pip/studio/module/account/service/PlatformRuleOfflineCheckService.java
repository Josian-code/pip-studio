package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformRuleOfflineCheckDTO;
import com.pip.studio.module.account.model.form.PlatformRuleOfflineCheckForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 只对固定规则版本运行合成字段/媒体元数据样例和本实例声明检查，不调用发布或租户能力。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleOfflineCheckService {
    /** 单个字段对象或图片元数据清单最多 16 KiB，避免无界内存/编译。 */
    private static final int MAX_SAMPLE_BYTES = 16 * 1024;
    private final SocialPlatformCatalogService catalogService;
    private final PlatformRuleService ruleService;
    private final PlatformRuleValidationService validationService;
    private final PlatformConfigDependencyQueryService dependencies;
    private final AdminPermissionService permissions;
    private final Validator validator;

    /**
     * 只读验证明确规则的合成字段与已部署代码声明；不持久化或提升规则状态。
     *
     * @param actor 当前认证管理员，仅需要全局配置读取权限
     * @param form 场景、规则 CAS/摘要及有界合成字段样例
     * @return 本次检查快照，不能作为平台联调通过的证明
     */
    public PlatformRuleOfflineCheckDTO check(CurrentUserIdentity actor, PlatformRuleOfflineCheckForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var scene = catalogService.scene(form.sceneKey());
        var rule = ruleService.rule(form.ruleBundleId());
        if (!Objects.equals(scene.version(), form.expectedSceneVersion())
                || !Objects.equals(rule.sceneKey(), scene.sceneKey())
                || !Objects.equals(rule.version(), form.expectedRuleVersion())
                || !Objects.equals(rule.ruleHash(), form.expectedRuleHash())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        boolean positive = false;
        boolean negative = false;
        boolean matched = true;
        boolean mediaChecked = form.samples().stream().anyMatch(
                sample -> sample != null && sample.mediaManifest() != null);
        boolean positiveMedia = false;
        boolean negativeMedia = false;
        var names = new HashSet<String>();
        var samples = new java.util.ArrayList<PlatformRuleOfflineCheckDTO.Sample>();
        for (var sample : form.samples()) {
            if (sample == null || !validator.validate(sample).isEmpty()
                    || sample.fields() == null || !sample.fields().isObject()
                    || sample.fields().toString().getBytes(StandardCharsets.UTF_8).length > MAX_SAMPLE_BYTES
                    || (sample.mediaManifest() != null) != mediaChecked
                    || (sample.expectedMediaAccepted() != null) != mediaChecked
                    || (mediaChecked && (!sample.mediaManifest().isObject()
                            || sample.mediaManifest().toString().getBytes(StandardCharsets.UTF_8).length > MAX_SAMPLE_BYTES))
                    || !names.add(sample.name())) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
            boolean expected = sample.expectedAccepted();
            positive |= expected;
            negative |= !expected;
            boolean accepted = validationService.acceptsFields(rule.spec(), sample.fields());
            matched &= expected == accepted;
            Boolean mediaAccepted = null;
            if (mediaChecked) {
                positiveMedia |= sample.expectedMediaAccepted();
                negativeMedia |= !sample.expectedMediaAccepted();
                mediaAccepted = dependencies.acceptsSyntheticMedia(rule.spec(), sample.mediaManifest());
                matched &= sample.expectedMediaAccepted().equals(mediaAccepted);
            }
            samples.add(new PlatformRuleOfflineCheckDTO.Sample(sample.name(), expected, accepted,
                    sample.expectedMediaAccepted(), mediaAccepted));
        }
        if (!positive || !negative) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "需要合法与拒绝各至少一个合成样例");
        }
        if (mediaChecked && (!positiveMedia || !negativeMedia)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "媒体样例需分别包含预期接受与预期拒绝");
        }
        var dependency = dependencies.inspect(scene, rule.ruleBundleId(), rule.spec());
        boolean projectionChecked = true;
        boolean projectionSupported = dependencies.supportsSyntheticProjection(scene, rule.spec());
        var missingCapabilities = new java.util.ArrayList<>(
                dependency.missingCapabilities().stream().map(value -> value.getValue()).toList());
        if (!projectionSupported) {
            missingCapabilities.add(PublishCapabilityReasonEnum.SYNTHETIC_PROJECTION_FAILED.getValue());
        }
        boolean passed = matched && dependency.platformIdentitySupported()
                && missingCapabilities.isEmpty();
        return new PlatformRuleOfflineCheckDTO(rule.ruleBundleId(), scene.version(), rule.version(),
                rule.ruleHash(), passed, dependency.platformIdentitySupported(), dependency.adapterVersion(),
                java.util.List.copyOf(missingCapabilities), mediaChecked, projectionChecked,
                java.util.List.copyOf(samples));
    }
}
