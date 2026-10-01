package com.pip.studio.module.account.service;

import com.pip.studio.common.enums.PlatformAdminActionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.form.PlatformConfigImportForm;
import com.pip.studio.module.account.model.form.PlatformDeliveryObservationForm;
import com.pip.studio.module.account.model.form.PlatformEvidenceSaveForm;
import com.pip.studio.module.account.model.form.PlatformRuleSaveForm;
import com.pip.studio.module.account.model.form.PlatformRuleOfflineRunForm;
import com.pip.studio.module.account.model.form.PlatformSceneSaveForm;
import com.pip.studio.module.account.model.form.PlatformSceneEmergencyDisableForm;
import com.pip.studio.module.account.model.form.SocialPlatformSaveForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/** 仅记录配置 Owner 的明确业务拒绝；不把提交时网络异常武断记为未提交。 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
@RequiredArgsConstructor
@Slf4j
public class PlatformConfigurationFailureAuditAspect {
    private final AuditLogService audit;

    /**
     * 在事务拦截器之外记录显式业务失败；审计使用原有独立事务，不随业务回滚。
     * 只取身份、稳定动作、数值 CAS 和严格 UUID，禁止读取完整包/规则/资料或异常文案。
     *
     * @param call 明确的配置 Owner 写方法之一
     * @return 原方法结果，不修改成功或异常语义
     * @throws Throwable 原始业务/基础设施异常；审计故障不得覆盖原错误
     */
    @Around("execution(public * com.pip.studio.module.account.service.SocialPlatformCatalogService.savePlatform(..))"
            + " || execution(public * com.pip.studio.module.account.service.SocialPlatformCatalogService.saveScene(..))"
            + " || execution(public * com.pip.studio.module.account.service.SocialPlatformCatalogService.emergencyDisable(..))"
            + " || execution(public * com.pip.studio.module.account.service.PlatformRuleService.saveDraft(..))"
            + " || execution(public * com.pip.studio.module.account.service.PlatformRuleOfflineRunService.record(..))"
            + " || execution(public * com.pip.studio.module.account.service.PlatformDeliveryObservationService.recordObservation(..))"
            + " || execution(public * com.pip.studio.module.account.service.PlatformEvidenceService.append(..))"
            + " || execution(public * com.pip.studio.module.account.service.PlatformConfigPackageService.importDrafts(..))"
            + " || execution(public * com.pip.studio.module.account.service.PlatformConfigPackageService.exportPackage(..))")
    public Object recordRejectedAction(ProceedingJoinPoint call) throws Throwable {
        try {
            return call.proceed();
        } catch (BusinessException rejected) {
            var args = call.getArgs();
            if (args.length >= 2 && args[0] instanceof CurrentUserIdentity actor
                    && actor.userId() != null && actor.userId() > 0) {
                var action = Arrays.stream(PlatformAdminActionEnum.values())
                        .filter(value -> value.getMethodName().equals(call.getSignature().getName())).findFirst();
                if (action.isPresent()) {
                    record(actor, action.get(), args[1], rejected);
                }
            }
            throw rejected;
        }
    }

    private void record(CurrentUserIdentity actor, PlatformAdminActionEnum action, Object form, BusinessException failure) {
        var summary = JsonPayloads.objectNode();
        Long resourceId = 0L;
        if (form instanceof PlatformConfigImportForm input && input.requestId() != null
                && input.requestId().matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")) {
            summary.put("requestId", input.requestId());
        } else if (form instanceof PlatformRuleSaveForm input) {
            resourceId = input.ruleBundleId() == null || input.ruleBundleId() <= 0 ? 0L : input.ruleBundleId();
            summary.put("expectedVersion", input.expectedVersion())
                    .put("expectedSceneVersion", input.expectedSceneVersion());
        } else if (form instanceof PlatformRuleOfflineRunForm input) {
            if (input.requestId() != null
                    && input.requestId().matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")) {
                summary.put("requestId", input.requestId());
            }
            if (input.check() != null) {
                resourceId = input.check().ruleBundleId() == null || input.check().ruleBundleId() <= 0
                        ? 0L : input.check().ruleBundleId();
                summary.put("expectedSceneVersion", input.check().expectedSceneVersion())
                        .put("expectedRuleVersion", input.check().expectedRuleVersion());
            }
        } else if (form instanceof PlatformDeliveryObservationForm input) {
            resourceId = input.ruleBundleId() == null || input.ruleBundleId() <= 0 ? 0L : input.ruleBundleId();
            if (input.requestId() != null
                    && input.requestId().matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")) {
                summary.put("requestId", input.requestId());
            }
            summary.put("expectedSceneVersion", input.expectedSceneVersion())
                    .put("expectedRuleVersion", input.expectedRuleVersion());
        } else if (form instanceof SocialPlatformSaveForm input) {
            summary.put("expectedVersion", input.expectedVersion());
        } else if (form instanceof PlatformSceneSaveForm input) {
            summary.put("expectedVersion", input.expectedVersion());
        } else if (form instanceof PlatformSceneEmergencyDisableForm input) {
            summary.put("expectedVersion", input.expectedVersion());
        } else if (form instanceof PlatformEvidenceSaveForm input) {
            summary.put("expectedSceneVersion", input.expectedSceneVersion())
                    .put("expectedRuleVersion", input.expectedRuleVersion());
        }
        try {
            audit.recordSystemFailureAction(actor.userId(), action.getResourceType(), resourceId, action.getValue(),
                    "unknown", String.valueOf(failure.getCodeInt()), summary);
        } catch (RuntimeException auditFailure) {
            log.warn("平台配置拒绝审计写入失败 action={} code={}", action.getValue(), failure.getCodeInt());
        }
    }
}
