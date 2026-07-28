package com.pip.studio.module.material.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Map;

/**
 * 模板主题配置快照。
 */
@Value
@Builder
public class ThemeConfigSnapshot {

    /**
     * 是否存在主题配置文件。
     */
    Boolean present;

    /**
     * 主题名称。
     */
    String name;

    /**
     * 主题说明。
     */
    String description;

    /**
     * 主题基础 CSS。
     */
    String baseCss;

    /**
     * 主题颜色配置。
     */
    Map<String, String> colors;

    public boolean presentValue() {
        return Boolean.TRUE.equals(present);
    }

    public String baseCssValue() {
        return baseCss == null ? "" : baseCss;
    }

    public String nameValue() {
        return name == null ? "" : name;
    }

    public String descriptionValue() {
        return description == null ? "" : description;
    }

    public String colorValue(String key, String defaultValue) {
        if (colors == null) {
            return defaultValue;
        }
        String value = colors.get(key);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
