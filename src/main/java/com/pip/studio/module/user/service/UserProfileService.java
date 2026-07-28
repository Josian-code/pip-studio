package com.pip.studio.module.user.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.PasswordCryptoUtils;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.form.UserProfileUpdateForm;
import com.pip.studio.module.user.model.vo.UserProfileUpdateVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.pip.studio.common.util.TextValues.trimToEmpty;

/**
 * 用户资料服务，负责用户身份资料更新。
 */
@Service
@RequiredArgsConstructor
public class UserProfileService {

    private final TbUserMapper userMapper;

    /**
     * 更新用户资料。
     *
     * @param userId 用户 ID
     * @param form   更新请求
     * @return 更新结果
     */
    @Transactional(rollbackFor = Exception.class)
    public UserProfileUpdateVO updateProfile(Long userId, UserProfileUpdateForm form) {
        TbUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        String nextPassword = trimToEmpty(form == null ? null : form.getPassword());
        if (nextPassword.isBlank()) {
            throw new BusinessException(Code.USER_PROFILE_INVALID);
        }
        String passwordDigest = PasswordCryptoUtils.normalizePasswordDigest(nextPassword);
        if (passwordDigest.isBlank()) {
            throw new BusinessException(Code.USER_PROFILE_INVALID);
        }

        TbUser update = new TbUser();
        update.setId(userId);
        update.setPasswordText(PasswordCryptoUtils.encryptPasswordDigest(passwordDigest));
        userMapper.updateById(update);
        return UserProfileUpdateVO.builder()
                .ok(true)
                .userId(userId)
                .name(user.getName())
                .build();
    }
}
