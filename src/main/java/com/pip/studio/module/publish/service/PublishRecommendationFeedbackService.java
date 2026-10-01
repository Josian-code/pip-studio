package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.publish.entity.TbPublishRecommendationFeedback;
import com.pip.studio.module.publish.mapper.TbPublishRecommendationFeedbackMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/** 当前操作者对精确定稿的主观推荐反馈，不改变账号画像或发布规则。 */
@Service
@RequiredArgsConstructor
public class PublishRecommendationFeedbackService {
    /** 当前唯一的前台反馈原因，不能推断版权、平台审核或账号权限。 */
    private static final String NOT_SUITABLE = "notSuitable";
    /** 推荐召回最多一百个候选，反馈只查询该有界集合。 */
    private static final int MAX_CANDIDATES = 100;
    /** 审计资源 ID 固定为精确定稿；账号标识只写入非敏感摘要。 */
    private static final String AUDIT_RESOURCE = "publish_recommendation_feedback";

    private final WorkspaceService workspaceService;
    private final ContentRevisionService revisionService;
    private final PlatformAccountIdentityService accountIdentityService;
    private final TbPublishRecommendationFeedbackMapper feedbackMapper;
    private final IdentifierGenerator identifierGenerator;
    private final AuditLogService auditService;

    /**
     * 标记本稿账号不适合；重复标记幂等，不禁止用户后来手动选择此账号。
     *
     * @param context 当前空间和操作者
     * @param contentBodyId 精确定稿
     * @param accountId 真实账号
     */
    @Transactional(rollbackFor = Exception.class)
    public void mark(WorkspaceRequestContext context, Long contentBodyId, Long accountId) {
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_WRITE);
        requireBody(context, contentBodyId);
        if (accountId == null || accountId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        accountIdentityService.snapshot(context, accountId);
        var row = new TbPublishRecommendationFeedback();
        row.setId(identifierGenerator.nextId(row).longValue());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setOperatorUserId(context.getOperatorUserId());
        row.setContentBodyId(contentBodyId);
        row.setPlatformAccountId(accountId);
        row.setReason(NOT_SUITABLE);
        if (feedbackMapper.mark(row) > 0) {
            auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, contentBodyId, "publish.recommendation.mark",
                    "", NOT_SUITABLE, JsonPayloads.objectNode().put("accountId", accountId));
        }
    }

    /**
     * 清除本人本稿的全部不适合标记；历史行保留，其他成员反馈不变。
     *
     * @param context 当前空间和操作者
     * @param contentBodyId 精确定稿
     */
    @Transactional(rollbackFor = Exception.class)
    public void clear(WorkspaceRequestContext context, Long contentBodyId) {
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_WRITE);
        requireBody(context, contentBodyId);
        int changed = feedbackMapper.clear(context.getWorkspaceId(), context.getOperatorUserId(), contentBodyId);
        if (changed > 0) {
            auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, contentBodyId, "publish.recommendation.clear",
                    "", "cleared", null);
        }
    }

    /**
     * 查询本人本稿的有效标记数，供前台显示重置入口。
     *
     * @param context 当前空间和操作者
     * @param contentBodyId 精确定稿
     * @return 有效标记数量
     */
    public int activeCount(WorkspaceRequestContext context, Long contentBodyId) {
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        requireBody(context, contentBodyId);
        return feedbackMapper.countActive(context.getWorkspaceId(), context.getOperatorUserId(), contentBodyId);
    }

    /**
     * 在已验证定稿与有界候选上取得本人标记，不做任意空间的全量反馈读取。
     *
     * @param context 当前空间和操作者
     * @param contentBodyId 精确定稿
     * @param accountIds 本轮召回的最多一百个账号
     * @return 本轮需降序/排除的账号 ID
     */
    public Set<Long> markedCandidates(WorkspaceRequestContext context, Long contentBodyId, List<Long> accountIds) {
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        if (contentBodyId == null || contentBodyId <= 0 || accountIds == null
                || accountIds.size() > MAX_CANDIDATES) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        if (accountIds.isEmpty()) return Set.of();
        return Set.copyOf(feedbackMapper.selectActiveAccountIds(context.getWorkspaceId(),
                context.getOperatorUserId(), contentBodyId, accountIds));
    }

    private void requireBody(WorkspaceRequestContext context, Long contentBodyId) {
        if (contentBodyId == null || contentBodyId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        revisionService.frozenDocument(context, contentBodyId);
    }
}
