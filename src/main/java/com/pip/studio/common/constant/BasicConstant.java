package com.pip.studio.common.constant;

/**
 * 基础常量，集中放置跨模块复用的通用常量。
 */
public final class BasicConstant {

    /**
     * 用户密码摘要落库 SM4 对称加密密钥，长度固定 16 字节。
     */
    public static final String USER_PASSWORD_SM4_KEY = "PipStudioSm4Key!";

    /**
     * 系统后台任务使用的不可登录主体用户 ID。
     */
    public static final long SYSTEM_PRINCIPAL_USER_ID = 1101000000000901L;

    /**
     * 公共热榜和系统 RSS 采集任务所属的独立系统 Workspace ID。
     */
    public static final long SYSTEM_WORKSPACE_ID = 1101000000000911L;

    /**
     * 系统主体在系统 Workspace 中的成员关系 ID。
     */
    public static final long SYSTEM_WORKSPACE_MEMBER_ID = 1101000000000921L;

    /**
     * 禁止创建基础常量实例。
     */
    private BasicConstant() {
    }
}
