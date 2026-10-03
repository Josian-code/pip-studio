package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.model.dto.PublishAttemptMonitorRowDTO;
import com.pip.studio.module.publish.model.form.PublishAttemptMonitorQueryForm;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 后台发布运行监控查询 Owner；只返回空间范围内的脱敏执行摘要。 */
@Service
@RequiredArgsConstructor
public class PublishAttemptMonitorQueryService {
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_TEXT_LENGTH = 128;

    private final AdminPermissionService adminPermissions;
    private final WorkspaceService workspaces;
    private final TbPublishAttemptMapper attempts;

    /**
     * 查询一个明确 Workspace 的发布尝试，不读取载荷正文、请求响应原文或凭据。
     *
     * @param actor 当前管理员身份
     * @param form 平台、场景、适配器、状态和时间筛选
     * @return 数据库分页的脱敏监控行
     */
    @Transactional(readOnly = true)
    public PageResponseVO<PublishAttemptMonitorRowDTO> page(
            CurrentUserIdentity actor, PublishAttemptMonitorQueryForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        if (form == null || form.getWorkspaceId() == null || form.getWorkspaceId() <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.getWorkspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        int page = normalizePage(form.getPage());
        int pageSize = normalizePageSize(form.getPageSize());
        if (form.getFromTime() != null && form.getToTime() != null
                && form.getFromTime().isAfter(form.getToTime())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String platformKey = normalize(form.getPlatformKey());
        String sceneKey = normalize(form.getSceneKey());
        String adapterKey = normalize(form.getAdapterKey());
        String status = normalize(form.getStatus());
        String failureCategory = normalize(form.getFailureCategory());
        long total = attempts.countMonitor(form.getWorkspaceId(), platformKey, sceneKey, adapterKey,
                status, failureCategory, form.getFromTime(), form.getToTime());
        if (total == 0) return new PageResponseVO<>(List.of(), 0L);
        List<PublishAttemptMonitorRowDTO> records = attempts.selectMonitorPage(form.getWorkspaceId(),
                platformKey, sceneKey, adapterKey, status, failureCategory, form.getFromTime(), form.getToTime(),
                (page - 1) * pageSize, pageSize).stream().map(this::sanitize).toList();
        return new PageResponseVO<>(records, total);
    }

    private PublishAttemptMonitorRowDTO sanitize(PublishAttemptMonitorRowDTO value) {
        return new PublishAttemptMonitorRowDTO(value.workspaceId(), value.attemptId(), value.publishPackageId(),
                value.packageVersionId(), value.platformAccountId(), value.platformKey(), value.sceneKey(),
                value.ruleBundleId(), value.ruleVersionNo(), value.ruleHash(), value.adapterKey(),
                value.adapterVersion(), value.actionType(), value.step(), value.status(), value.failureCategory(),
                value.errorCode(), sanitizeMessage(value.errorMessage()), null, value.externalRefPresent(),
                value.planId(), value.planTargetId(), value.claimVersion(),
                value.startedTime(), value.finishedTime());
    }

    private String sanitizeMessage(String value) {
        if (value == null || value.isBlank()) return null;
        String sanitized = value.replaceAll("(?i)(token|secret|password|authorization|cookie)\\s*[:=]\\s*[^\\s,;]+",
                "$1=[redacted]");
        return sanitized.length() <= 512 ? sanitized : sanitized.substring(0, 512);
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim();
        if (normalized.length() > MAX_TEXT_LENGTH) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return normalized;
    }

    private int normalizePage(Integer value) {
        int page = value == null ? 1 : value;
        if (page < 1 || page > 1_000_000) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return page;
    }

    private int normalizePageSize(Integer value) {
        int size = value == null ? 20 : value;
        if (size < 1 || size > MAX_PAGE_SIZE) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return size;
    }
}
