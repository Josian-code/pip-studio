package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.form.AccountContentDefaultsSaveForm;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/** 明确采用旧默认的事务入口；画像持久化仍复用既有 AccountProfile Owner。 */
@Service
@RequiredArgsConstructor
public class AccountContentDefaultsService {
    private final PlatformAccountIdentityService identities;
    private final AccountScenePreferenceService scenePreferences;
    private final AccountProfileService profiles;
    private final Validator validator;

    /**
     * 保存独立默认，明确采用旧微信配置时在同一账号锁内复核旧偏好版本。
     * @param context 当前空间及操作者，按管理权限锁定账号
     * @param form 用户查看的画像版本、可选旧偏好版本及最终默认
     * @return 统一画像快照；不更改连接、历史任务或已确认发布包
     */
    @Transactional(rollbackFor = Exception.class)
    public AccountProfileSnapshotDTO save(WorkspaceRequestContext context, AccountContentDefaultsSaveForm form) {
        if (form == null || !validator.validate(form).isEmpty()) throw new BusinessException(Code.ACCOUNT_PROFILE_INVALID);
        if (!Objects.equals(context.getWorkspaceId(), form.workspaceId())) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        identities.lockAccount(context, form.accountId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        if (Boolean.TRUE.equals(form.migrateSceneDefaults())) {
            var legacy = scenePreferences.snapshot(context, form.accountId());
            String expected = form.expectedScenePreferenceVersion() == null ? null : form.expectedScenePreferenceVersion().toString();
            if (!legacy.supported() || !Objects.equals(legacy.version(), expected)
                    || legacy.identityVersion() != form.expectedIdentityVersion()) {
                throw new BusinessException(Code.ACCOUNT_VERSION_CONFLICT, "旧场景默认已变化，请重新查看后采用");
            }
        }
        return profiles.saveDefaults(context, form);
    }
}
