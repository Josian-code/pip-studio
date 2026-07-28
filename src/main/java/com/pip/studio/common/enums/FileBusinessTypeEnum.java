package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.Locale;

/**
 * 文件上传业务类型，对应 Pip Studio 在 MinIO 项目目录下的一级业务场景。
 */
@Getter
public enum FileBusinessTypeEnum {

    /**
     * 用户资料文件。
     */
    USER("user", "用户资料"),
    /**
     * 工作空间文件。
     */
    WORKSPACE("workspace", "工作空间"),
    /**
     * 平台账号文件。
     */
    ACCOUNT("account", "平台账号"),
    /**
     * 灵感选题文件。
     */
    INSPIRATION("inspiration", "灵感选题"),
    /**
     * 内容创作文件。
     */
    CONTENT("content", "内容创作"),
    /**
     * 素材管理文件。
     */
    MATERIAL("material", "素材管理"),
    /**
     * 发布交付文件。
     */
    PUBLISH("publish", "发布交付"),
    /**
     * 任务产物文件。
     */
    EXECUTION("execution", "任务产物"),
    /**
     * 智能助手文件。
     */
    AGENT("agent", "智能助手"),
    /**
     * 工具能力文件。
     */
    TOOL("tool", "工具能力"),
    /**
     * 后台管理文件。
     */
    ADMIN("admin", "后台管理");

    /**
     * 业务类型值，同时作为 MinIO 业务场景目录。
     */
    private final String value;

    /**
     * 中文说明。
     */
    private final String desc;

    FileBusinessTypeEnum(String value, String desc) {
        this.value = value;
        this.desc = desc;
    }

    /**
     * 根据接口参数解析文件业务类型。
     *
     * @param value 业务类型值
     * @return 匹配的业务类型，不匹配时返回 null
     */
    public static FileBusinessTypeEnum fromValue(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(normalized))
                .findFirst()
                .orElse(null);
    }
}
