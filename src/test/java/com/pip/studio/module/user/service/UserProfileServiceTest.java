package com.pip.studio.module.user.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.PasswordCryptoUtils;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.form.UserProfileUpdateForm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserProfileServiceTest {

    @Mock
    private TbUserMapper userMapper;

    @Test
    void updateProfileRejectsBlankPassword() {
        when(userMapper.selectById(77L)).thenReturn(user(77L, "tester"));

        UserProfileUpdateForm form = new UserProfileUpdateForm();
        form.setPassword("");

        assertThatThrownBy(() -> service().updateProfile(77L, form))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.USER_PROFILE_INVALID.getCode());
        verify(userMapper, never()).updateById(any(TbUser.class));
    }

    @Test
    void updateProfileUpdatesPasswordOnly() {
        when(userMapper.selectById(77L)).thenReturn(user(77L, "tester"));

        UserProfileUpdateForm form = new UserProfileUpdateForm();
        form.setPassword("5f4dcc3b5aa765d61d8327deb882cf99");

        service().updateProfile(77L, form);

        ArgumentCaptor<TbUser> captor = ArgumentCaptor.forClass(TbUser.class);
        verify(userMapper).updateById(captor.capture());
        assertThat(captor.getValue().getName()).isNull();
        assertThat(PasswordCryptoUtils.decryptPasswordDigest(captor.getValue().getPasswordText()))
                .isEqualTo("5f4dcc3b5aa765d61d8327deb882cf99");
    }

    private UserProfileService service() {
        return new UserProfileService(userMapper);
    }

    private TbUser user(Long id, String name) {
        TbUser user = new TbUser();
        user.setId(id);
        user.setName(name);
        user.setRole("user");
        return user;
    }
}
