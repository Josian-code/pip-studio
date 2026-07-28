package com.pip.studio.module.user.service;

import com.pip.studio.module.user.entity.TbUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 当前请求用户上下文。
 */
@Component
@RequiredArgsConstructor
public class CurrentUserContext {

    /**
     * 当前请求中保存用户 ID 的属性名。
     */
    public static final String REQUEST_USER_ID_ATTRIBUTE = "pip.current_user_id";

    /**
     * 当前请求中保存用户实体的属性名。
     */
    public static final String REQUEST_USER_ATTRIBUTE = "pip.current_user";

    private final AuthSessionService authSessionService;

    /**
     * 读取当前请求中的用户实体。
     *
     * @return 当前用户实体，未登录或请求上下文不存在时返回 null
     */
    public TbUser currentUser() {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return null;
        }
        Object currentUser = request.getAttribute(REQUEST_USER_ATTRIBUTE);
        return currentUser instanceof TbUser user ? user : null;
    }

    /**
     * 读取当前请求中的用户 ID。
     *
     * @return 当前用户 ID，未登录或请求上下文不存在时返回 null
     */
    public Long currentUserId() {
        HttpServletRequest request = currentRequest();
        if (request != null) {
            Object currentUserId = request.getAttribute(REQUEST_USER_ID_ATTRIBUTE);
            if (currentUserId instanceof Number number) {
                return number.longValue();
            }
        }
        return authSessionService.currentUserId();
    }

    /**
     * 读取当前线程绑定的 HTTP 请求。
     *
     * @return 当前 HTTP 请求，不存在时返回 null
     */
    private HttpServletRequest currentRequest() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return null;
        }
        return attributes.getRequest();
    }
}
