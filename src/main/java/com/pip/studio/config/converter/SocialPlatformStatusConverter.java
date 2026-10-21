package com.pip.studio.config.converter;

import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

/** MVC 平台目录筛选使用与 JSON 相同的 active/disabled 协议值。 */
@Component
public class SocialPlatformStatusConverter implements Converter<String, SocialPlatformStatusEnum> {
    @Override
    public SocialPlatformStatusEnum convert(String source) {
        if (source.isBlank()) {
            return null;
        }
        for (var status : SocialPlatformStatusEnum.values()) {
            if (status.getValue().equals(source)) {
                return status;
            }
        }
        throw new IllegalArgumentException("平台状态必须使用约定的字符串值");
    }
}
