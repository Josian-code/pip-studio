package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.account.entity.TbPlatformRuleBundle;
import com.pip.studio.module.account.entity.TbPlatformRuleTransition;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleTransitionMapper;
import com.pip.studio.module.account.model.dto.PlatformChangeLogDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.admin.service.AdminPermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/**
 * 平台版本与治理变更查询 Owner。
 *
 * <p>只组合 account 已有的不可变规则版本和治理转移事实，不复制审计表，
 * 也不把规则正文或租户数据暴露给后台列表。</p>
 */
@Service
@RequiredArgsConstructor
public class PlatformChangeLogQueryService {
    private static final int MAX_PAGE_SIZE = 50;

    private final AdminPermissionService permissions;
    private final TbPlatformRuleBundleMapper rules;
    private final TbPlatformRuleTransitionMapper transitions;

    /** 按平台分页读取规则版本与生命周期变更摘要。 */
    public PageResponseVO<PlatformChangeLogDTO> page(CurrentUserIdentity actor, String platformKey,
            int page, int pageSize) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (platformKey == null || platformKey.isBlank() || page < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new com.pip.studio.common.exception.BusinessException(
                    com.pip.studio.common.code.Code.PARAM_VERIFY_FAILED);
        }
        String prefix = platformKey.strip() + ".";
        int maxRows = Math.min(5000, Math.max(100, (page + 1) * pageSize * 2));
        var ruleRows = rules.selectList(Wrappers.<TbPlatformRuleBundle>lambdaQuery()
                .likeRight(TbPlatformRuleBundle::getSceneKey, prefix)
                .orderByDesc(TbPlatformRuleBundle::getUpdateTime)
                .orderByDesc(TbPlatformRuleBundle::getId)
                .last("limit " + maxRows));
        var transitionRows = transitions.selectList(Wrappers.<TbPlatformRuleTransition>lambdaQuery()
                .likeRight(TbPlatformRuleTransition::getSceneKey, prefix)
                .orderByDesc(TbPlatformRuleTransition::getCreateTime)
                .orderByDesc(TbPlatformRuleTransition::getId)
                .last("limit " + maxRows));

        List<PlatformChangeLogDTO> all = new ArrayList<>();
        ruleRows.forEach(row -> all.add(new PlatformChangeLogDTO(row.getUpdateTime(),
                "ruleVersion", row.getSceneKey() + "#" + row.getVersionNo(), null, row.getStatus(),
                "recorded", null, row.getRuleHash(), row.getUpdateUserId())));
        transitionRows.forEach(row -> all.add(new PlatformChangeLogDTO(row.getCreateTime(),
                "ruleTransition", row.getSceneKey() + "#" + row.getRuleBundleId(),
                row.getBeforeStatus(), row.getAfterStatus(), "succeeded", row.getRequestId(), row.getRuleHash(),
                row.getCreateUserId())));
        all.sort(Comparator.comparing(PlatformChangeLogDTO::occurredAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        long total = all.size();
        int from = Math.min((page - 1) * pageSize, all.size());
        int to = Math.min(from + pageSize, all.size());
        return new PageResponseVO<>(all.subList(from, to), total);
    }
}
