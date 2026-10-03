package com.pip.studio.module.admin.service;

import com.pip.studio.common.enums.AdminPermissionActionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.admin.model.form.AdminPermissionDecisionForm;
import com.pip.studio.module.admin.model.form.AdminPermissionPrepareForm;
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

/** 事务之外记录授权维护的明确拒绝，不把基础设施或提交未知错误记为未授权。 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
@RequiredArgsConstructor
@Slf4j
public class AdminPermissionFailureAuditAspect {
    private final AuditLogService audit;

    /**
     * 只取真实操作者和有限定位字段，不记录原因正文、用户名称或异常消息。
     *
     * @param call 三个授权维护 Owner 写入口之一
     * @return 原业务结果
     * @throws Throwable 原异常；审计失败不能覆盖原拒绝
     */
    @Around("execution(public * com.pip.studio.module.admin.service.AdminPermissionMaintenanceService.prepare(..))"
            + " || execution(public * com.pip.studio.module.admin.service.AdminPermissionMaintenanceService.confirm(..))"
            + " || execution(public * com.pip.studio.module.admin.service.AdminPermissionMaintenanceService.cancel(..))")
    public Object recordRejectedAction(ProceedingJoinPoint call) throws Throwable {
        try {
            return call.proceed();
        } catch (BusinessException failure) {
            var args = call.getArgs();
            if (args.length == 2 && args[0] instanceof CurrentUserIdentity actor
                    && actor.userId() != null && actor.userId() > 0) {
                var action = Arrays.stream(AdminPermissionActionEnum.values())
                        .filter(value -> value.getMethodName().equals(call.getSignature().getName())).findFirst();
                if (action.isPresent()) {
                    var summary = JsonPayloads.objectNode();
                    long resourceId = 0L;
                    if (args[1] instanceof AdminPermissionDecisionForm form && form.commandId() != null && form.commandId() > 0) {
                        resourceId = form.commandId();
                        summary.put("commandId", form.commandId().toString());
                    } else if (args[1] instanceof AdminPermissionPrepareForm form && form.requestId() != null
                            && form.requestId().matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")) {
                        summary.put("requestId", form.requestId());
                    }
                    try {
                        audit.recordSystemFailureAction(actor.userId(), "command_request", resourceId,
                                action.get().getValue(), "unknown", String.valueOf(failure.getCodeInt()), summary);
                    } catch (RuntimeException auditFailure) {
                        log.warn("授权变更拒绝审计写入失败 action={} code={}", action.get().getValue(), failure.getCodeInt());
                    }
                }
            }
            throw failure;
        }
    }
}
