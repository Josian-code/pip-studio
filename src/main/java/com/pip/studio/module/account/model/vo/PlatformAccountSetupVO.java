package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.AccountConnectionParametersDTO;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountSetupDTO;
import java.util.List;

/** 新增表单只返回用户需填写的定义，平台版本保持字符串精度。 */
public record PlatformAccountSetupVO(String platformKey, String platformVersion,
        List<AccountConnectionParametersDTO.MethodDTO> methods, List<String> platformDeclaredContentTypes,
        AccountContentDefaultsDTO platformContentDefaults) {
    public static PlatformAccountSetupVO from(PlatformAccountSetupDTO value) {
        return new PlatformAccountSetupVO(value.platformKey(), String.valueOf(value.platformVersion()),
                value.methods(), value.platformDeclaredContentTypes(), value.platformContentDefaults());
    }
}
