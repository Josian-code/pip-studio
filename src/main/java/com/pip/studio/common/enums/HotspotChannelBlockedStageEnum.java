package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点渠道采集卡点阶段。
 */
@Getter
public enum HotspotChannelBlockedStageEnum {

    /**
     * 缺少发现入口、公开 URL 或桥接实例。
     */
    DISCOVER_URL("discover_url", "发现入口缺失"),
    /**
     * 外部请求、网络、超时或平台返回异常。
     */
    FETCH("fetch", "抓取失败"),
    /**
     * 响应解析、字段映射或空榜异常。
     */
    PARSE("parse", "解析失败"),
    /**
     * 需要登录态、Cookie、授权或账号环境。
     */
    AUTH("auth", "认证授权"),
    /**
     * adapter 登录流程失败。
     */
    LOGIN("login", "登录失败"),
    /**
     * adapter Cookie 或会话 Cookie 缺失 / 无效。
     */
    COOKIE("cookie", "Cookie 异常"),
    /**
     * 需要签名、逆向参数或私有请求校验。
     */
    SIGNATURE("signature", "签名校验"),
    /**
     * 触发平台频控、限流或冷却。
     */
    RATE_LIMIT("rate_limit", "频控限流"),
    /**
     * 触发验证码、人机校验或风控页面。
     */
    CAPTCHA("captcha", "验证码风控"),
    /**
     * 浏览器渲染、页面等待或 CDP 执行失败。
     */
    RENDER("render", "浏览器渲染"),
    /**
     * adapter 会话已过期。
     */
    SESSION_EXPIRED("session_expired", "会话过期"),
    /**
     * adapter 凭据无效。
     */
    CREDENTIAL_INVALID("credential_invalid", "凭据无效"),
    /**
     * adapter 代理不可用。
     */
    PROXY_FAILED("proxy_failed", "代理失败"),
    /**
     * Bridge 实例不可用。
     */
    BRIDGE_INSTANCE_DOWN("bridge_instance_down", "桥接实例不可用"),
    /**
     * Bridge 路由请求或解析失败。
     */
    BRIDGE_ROUTE_FAILED("bridge_route_failed", "桥接路由失败"),
    /**
     * Bridge 路由未进入白名单。
     */
    BRIDGE_ROUTE_FORBIDDEN("bridge_route_forbidden", "桥接路由未授权"),
    /**
     * 原平台阻断 Bridge route。
     */
    SOURCE_BLOCKED("source_blocked", "原平台阻断"),
    /**
     * 原平台需要认证。
     */
    SOURCE_AUTH_REQUIRED("source_auth_required", "原平台需要认证"),
    /**
     * 涉及平台条款、版权、合规或法律风险。
     */
    LEGAL("legal", "法务合规"),
    /**
     * 渠道明确被合规门禁阻断。
     */
    LEGAL_BLOCKED("legal_blocked", "合规阻断"),
    /**
     * 需要人工登录、验证或接管。
     */
    HUMAN_REQUIRED("human_required", "需要人工处理"),
    /**
     * 许可证、开源协议或商业使用风险。
     */
    LICENSE("license", "许可证风险"),
    /**
     * 稳定性不足、强反爬或需要专项攻关。
     */
    STABILITY("stability", "稳定性风险");

    /**
     * 卡点阶段值，写入采集记录诊断 JSON。
     */
    private final String value;
    /**
     * 中文描述，用于后台展示和接口说明。
     */
    private final String desc;

    HotspotChannelBlockedStageEnum(String value, String desc) {
        this.value = value;
        this.desc = desc;
    }

    /**
     * 默认卡点阶段。
     *
     * @return 默认阶段值
     */
    public static String defaultValue() {
        return FETCH.value;
    }

    /**
     * 返回设计允许的全部卡点阶段值，顺序与设计文档保持一致。
     *
     * @return 允许阶段值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotChannelBlockedStageEnum::getValue).toList();
    }

    /**
     * 判断卡点阶段是否在设计词表内。
     *
     * @param value 卡点阶段值
     * @return 是否允许
     */
    public static boolean isAllowedValue(String value) {
        String stage = clean(value);
        return Arrays.stream(values()).anyMatch(item -> item.value.equals(stage));
    }

    /**
     * 清理卡点阶段，空值或未知值回落到默认 fetch。
     *
     * @param value 原始阶段值
     * @return 清理后的阶段值
     */
    public static String normalizeOrDefault(String value) {
        String stage = clean(value);
        return isAllowedValue(stage) ? stage : defaultValue();
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
