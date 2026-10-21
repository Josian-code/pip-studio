package com.pip.studio.module.account.model.dto;

import java.util.List;

/** 新增账号前的只读表单定义，不创建账号或暴露系统应用参数。 */
public record PlatformAccountSetupDTO(String platformKey, Long platformVersion,
        List<AccountConnectionParametersDTO.MethodDTO> methods, List<String> platformDeclaredContentTypes,
        AccountContentDefaultsDTO platformContentDefaults) {}
