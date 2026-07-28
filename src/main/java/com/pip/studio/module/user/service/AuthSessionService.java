package com.pip.studio.module.user.service;

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 认证会话服务，集中封装 Sa-Token 登录态读写。
 */
@Service
public class AuthSessionService {

    /**
     * 旧 HttpSession 中保存用户 ID 的键名，仅用于迁移到 Sa-Token 登录态。
     */
    public static final String LEGACY_SESSION_USER_ID = "user_id";

    /**
     * 写入当前用户登录态。
     *
     * @param userId 用户 ID
     */
    public void login(Long userId) {
        if (userId == null) {
            return;
        }
        StpUtil.login(userId);
    }

    /**
     * 读取当前认证 token 名称，前端用同名请求头提交本地保存的 token。
     *
     * @return token 名称
     */
    public String currentTokenName() {
        return StpUtil.getTokenName();
    }

    /**
     * 读取当前登录刚创建或当前请求携带的认证 token 值。
     *
     * @return token 值，未登录时返回空字符串
     */
    public String currentTokenValue() {
        try {
            String tokenValue = StpUtil.getTokenValue();
            return tokenValue == null ? "" : tokenValue;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    /**
     * 清理当前请求对应的登录态。
     */
    public void logout() {
        try {
            if (StpUtil.isLogin()) {
                StpUtil.logout();
            }
        } catch (RuntimeException ignored) {
            // 登出场景允许没有可用 Sa-Token 上下文。
        }
    }

    /**
     * 注销指定用户除当前 token 之外的其他登录态。
     *
     * @param userId 用户 ID
     * @return 注销的 token 数量
     */
    public int logoutOtherTokens(Long userId) {
        if (userId == null) {
            return 0;
        }
        String currentToken = currentTokenValue();
        int count = 0;
        try {
            List<String> tokens = StpUtil.getTokenValueListByLoginId(userId);
            for (String token : tokens) {
                if (token == null || token.isBlank() || token.equals(currentToken)) {
                    continue;
                }
                StpUtil.logoutByTokenValue(token);
                count++;
            }
        } catch (RuntimeException ignored) {
            return count;
        }
        return count;
    }

    /**
     * 注销指定用户所有登录态。
     *
     * @param userId 用户 ID
     */
    public void logoutAllTokens(Long userId) {
        if (userId == null) {
            return;
        }
        try {
            StpUtil.logout(userId);
        } catch (RuntimeException ignored) {
            // 注销账号场景允许没有可用 Sa-Token 上下文。
        }
    }

    /**
     * 读取当前 Sa-Token 登录用户 ID。
     *
     * @return 当前用户 ID，未登录或无法解析时返回 null
     */
    public Long currentUserId() {
        try {
            return longValue(StpUtil.getLoginIdDefaultNull());
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private Long longValue(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
