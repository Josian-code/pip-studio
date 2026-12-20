package com.pip.studio.config.web.filter;


import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.user.service.AuthSessionService;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import jakarta.servlet.*;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.charset.StandardCharsets;


/**
 * 认证过滤器，负责解析当前请求的用户上下文。
 */
@Component
@RequiredArgsConstructor
public class AuthFilter implements Filter {

    private final TbUserMapper userMapper;
    private final AuthSessionService authSessionService;
    private final ObjectMapper objectMapper;
    private final Environment environment;

    /**
     * 初始化认证过滤器。
     *
     * @param filterConfig 过滤器配置
     * @throws ServletException 初始化异常
     */
    @Override
    public void init(FilterConfig filterConfig) throws ServletException {

    }

    /**
     * 执行认证过滤链处理。
     *
     * @param request     请求对象
     * @param response    响应对象
     * @param filterChain 过滤器链
     * @throws IOException      IO 异常
     * @throws ServletException Servlet 异常
     */
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain filterChain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        attachCurrentUser(req);

        String requestURI = req.getServletPath();
        // 放行 Swagger 和 Knife4j 相关接口。
        if (requestURI.startsWith("/swagger-resources") ||
                requestURI.startsWith("/v3/api-docs") ||
                requestURI.startsWith("/doc.html") ||
                requestURI.startsWith("/webjars") ||
                requestURI.startsWith("/fix/") ||
                isStaticResource(requestURI) ||
                isAnonymousUserApi(requestURI) ||
                // 仅连接程序的单一 POST 入口使用独立的设备证明，不能用于登录或其他接口。
                ("/execution/device/client".equals(requestURI) && "POST".equals(req.getMethod())
                        && req.getHeader("X-Pip-Device") != null) ||
                // 原生 video 不能携带登录请求头；仅此资源接口由 Service 校验单媒体短期凭证。
                ("/inspiration/subscription/item/media/stream".equals(requestURI)
                        && ("GET".equals(req.getMethod()) || "HEAD".equals(req.getMethod()))) ||
                ("/publish/testReview/callback".equals(requestURI)
                        && environment.acceptsProfiles(Profiles.of("test & !prod")))) {
            filterChain.doFilter(request, response);
            return;
        }
        if (req.getAttribute(CurrentUserContext.REQUEST_USER_ID_ATTRIBUTE) == null) {
            writeNotLoginResponse((HttpServletResponse) response);
            return;
        }
        filterChain.doFilter(request, response);
    }

    /**
     * 从会话解析当前用户并写入请求上下文。
     *
     * @param request 当前 HTTP 请求
     */
    private void attachCurrentUser(HttpServletRequest request) {
        Long userId = authSessionService.currentUserId();
        if (userId == null) {
            userId = handoffSessionUserId(request.getSession(false));
        }
        if (userId == null) {
            return;
        }
        TbUser user = userMapper.selectById(userId);
        if (user == null || "deactivated".equals(user.getStatus())) {
            authSessionService.logout();
            clearSessionUserId(request.getSession(false));
            return;
        }
        request.setAttribute(CurrentUserContext.REQUEST_USER_ID_ATTRIBUTE, userId);
        request.setAttribute(CurrentUserContext.REQUEST_USER_ATTRIBUTE, user);
    }

    private Long handoffSessionUserId(HttpSession session) {
        if (session == null) {
            return null;
        }
        Long userId = longValue(session.getAttribute(AuthSessionService.LEGACY_SESSION_USER_ID));
        if (userId != null) {
            authSessionService.login(userId);
            session.removeAttribute(AuthSessionService.LEGACY_SESSION_USER_ID);
        }
        return userId;
    }

    private void clearSessionUserId(HttpSession session) {
        if (session != null) {
            session.removeAttribute(AuthSessionService.LEGACY_SESSION_USER_ID);
        }
    }

    private boolean isAnonymousUserApi(String requestURI) {
        return "/user/session".equals(requestURI)
                || "/user/auth/login".equals(requestURI)
                || "/user/auth/register".equals(requestURI)
                || "/inspiration/hotspot/websub/callback".equals(requestURI);
    }

    private boolean isStaticResource(String requestURI) {
        return "/".equals(requestURI)
                || "/index.html".equals(requestURI)
                || "/admin/index.html".equals(requestURI)
                || "/favicon.ico".equals(requestURI)
                || requestURI.startsWith("/assets/")
                || requestURI.startsWith("/static/")
                || requestURI.endsWith(".js")
                || requestURI.endsWith(".css")
                || requestURI.endsWith(".png")
                || requestURI.endsWith(".jpg")
                || requestURI.endsWith(".jpeg")
                || requestURI.endsWith(".webp")
                || requestURI.endsWith(".gif")
                || requestURI.endsWith(".avif")
                || requestURI.endsWith(".bmp")
                || requestURI.endsWith(".svg")
                || requestURI.endsWith(".ico")
                || requestURI.endsWith(".woff")
                || requestURI.endsWith(".woff2");
    }

    private void writeNotLoginResponse(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(), BaseResultFactory.produceEmptyResult(Code.NOT_LOGIN));
    }

    /**
     * 将会话中的用户 ID 转为长整型。
     *
     * @param value 原始用户 ID
     * @return 长整型用户 ID，无法解析时返回 null
     */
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

    /**
     * 销毁认证过滤器。
     */
    @Override
    public void destroy() {
    }
}
