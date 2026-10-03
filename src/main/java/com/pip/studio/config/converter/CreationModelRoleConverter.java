package com.pip.studio.config.converter;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

/** MVC 查询参数使用与 JSON 相同的稳定角色值，非法值交给统一参数错误处理。 */
@Component
public class CreationModelRoleConverter implements Converter<String, CreationModelRoleEnum> {
    @Override
    public CreationModelRoleEnum convert(String source) {
        return CreationModelRoleEnum.fromValue(source);
    }
}
