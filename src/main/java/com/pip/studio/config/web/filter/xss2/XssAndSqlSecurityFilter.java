package com.pip.studio.config.web.filter.xss2;

import cn.hutool.core.io.IoUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@Slf4j
@Component
public class XssAndSqlSecurityFilter implements Filter {

    @Autowired
    private XssAndSqlSecurityConfig config;

    @Autowired
    private XssAndSqlSecurityScanner detector;

    /**
     * JSON 请求体递归扫描最大深度。
     */
    private static final int MAX_JSON_DEPTH = 10;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    /**
     * 初始化安全过滤器。
     *
     * @param filterConfig 过滤器配置
     * @throws ServletException 初始化异常
     */
    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
    }

    /**
     * 执行 XSS 和 SQL 注入检测。
     *
     * @param servletRequest  请求对象
     * @param servletResponse 响应对象
     * @param chain           过滤器链
     * @throws IOException      IO 异常
     * @throws ServletException Servlet 异常
     */
    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) servletRequest;
        HttpServletResponse response = (HttpServletResponse) servletResponse;

        // 全局开关关闭则直接放行
        if (!config.getEnabled()) {
            chain.doFilter(request, response);
            return;
        }

        String requestPath = request.getRequestURI();

        // 跳过静态资源文件
        if (isStaticResource(requestPath)) {
            chain.doFilter(request, response);
            return;
        }

        // 根据 include/exclude 配置决定是否需要过滤
        if (!shouldFilter(requestPath)) {
            chain.doFilter(request, response);
            return;
        }

        // 检查 URL 参数
        if (config.getCheckUrlParameters()) {
            String threat = checkUrlParameters(request);
            if (threat != null) {
                log.warn("URL参数检测到威胁: {}, 路径: {}", threat, requestPath);
                buildErrorResponse(response, threat);
                return;
            }
        }

        // 检查请求头
        if (config.getCheckHeaders()) {
            String threat = checkHeaders(request);
            if (threat != null) {
                log.warn("请求头检测到威胁: {}, 路径: {}", threat, requestPath);
                buildErrorResponse(response, threat);
                return;
            }
        }

        // 检查请求体
        if (config.getCheckRequestBody() && hasRequestBody(request)) {
            CachedBodyHttpServletRequest cachedRequest = new CachedBodyHttpServletRequest(request);
            String body = new String(cachedRequest.getCachedBody(), StandardCharsets.UTF_8);
            String threat = checkBodyContent(body, request);
            if (threat != null) {
                log.warn("请求体检测到威胁: {}", threat);
                buildErrorResponse(response, threat);
                return;
            }
            chain.doFilter(cachedRequest, response);
            return;
        }

        chain.doFilter(request, response);
    }

    /**
     * 销毁安全过滤器。
     */
    @Override
    public void destroy() {
    }

    /**
     * 判断是否为静态资源
     */
    private boolean isStaticResource(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        return path.matches("(?i).*\\.(css|js|png|jpg|jpeg|webp|gif|avif|bmp|ico|woff|woff2|ttf|eot|svg|pdf|txt|map)(\\?.*)?$");
    }

    /**
     * 判断当前路径是否需要执行安全过滤。
     *
     * @param path 请求路径
     * @return 是否需要过滤
     */
    private boolean shouldFilter(String path) {
        // exclude 优先级高于 include
        for (String pattern : config.getExcludeUrlPatterns()) {
            if (pathMatcher.match(pattern, path)) {
                return false;
            }
        }
        for (String pattern : config.getIncludeUrlPatterns()) {
            if (pathMatcher.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 检测 URL 参数和请求路径中的安全威胁。
     *
     * @param request HTTP 请求
     * @return 威胁描述，没有威胁时返回 null
     */
    private String checkUrlParameters(HttpServletRequest request) {
        Map<String, String[]> parameterMap = request.getParameterMap();
        for (Map.Entry<String, String[]> entry : parameterMap.entrySet()) {
            String name = entry.getKey();
            if (detector.shouldExcludeParameter(name, config)) continue;
            for (String value : entry.getValue()) {
                if (StringUtils.hasText(value)) {
                    String threat = detector.detectFieldThreat(name, value, config);
                    if (threat != null) {
                        return String.format("URL参数 '%s' 中%s", name, threat);
                    }
                }
            }
        }
        // 扫描路径本身
        String pathThreat = detector.detectThreat(request.getRequestURI(), config);
        if (pathThreat != null) {
            return "请求路径中" + pathThreat;
        }
        return null;
    }

    /**
     * 检测请求头中的安全威胁。
     *
     * @param request HTTP 请求
     * @return 威胁描述，没有威胁时返回 null
     */
    private String checkHeaders(HttpServletRequest request) {
        String[] checkHeaders = {"Referer", "User-Agent", "X-Forwarded-For"};
        for (String h : checkHeaders) {
            String v = request.getHeader(h);
            if (StringUtils.hasText(v)) {
                String threat = detector.detectThreat(v, config);
                if (threat != null) {
                    return String.format("请求头 '%s' 中%s", h, threat);
                }
            }
        }
        return null;
    }

    /**
     * 判断请求是否可能包含请求体。
     *
     * @param request HTTP 请求
     * @return 是否包含请求体
     */
    private boolean hasRequestBody(HttpServletRequest request) {
        String method = request.getMethod();
        return "POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method);
    }

    /**
     * 按内容类型检测请求体安全威胁。
     *
     * @param body    请求体文本
     * @param request HTTP 请求
     * @return 威胁描述，没有威胁时返回 null
     */
    private String checkBodyContent(String body, HttpServletRequest request) {
        String ct = request.getHeader(HttpHeaders.CONTENT_TYPE);
        if (ct != null) {
            if (ct.contains("application/json")) {
                return checkJsonBody(body);
            } else if (ct.contains("application/x-www-form-urlencoded")) {
                return checkFormBody(body);
            }
        }
        return detector.detectThreat(body, config);
    }

    /**
     * 检测 JSON 请求体安全威胁。
     *
     * @param jsonStr JSON 字符串
     * @return 威胁描述，没有威胁时返回 null
     */
    private String checkJsonBody(String jsonStr) {
        try {
            JsonNode json = OBJECT_MAPPER.readTree(jsonStr);
            return checkJsonValue(json, "", 0);
        } catch (Exception e) {
            return detector.detectThreat(jsonStr, config);
        }
    }

    /**
     * 递归检测 JSON 值安全威胁。
     *
     * @param value JSON 值
     * @param path  当前字段路径
     * @param depth 当前递归深度
     * @return 威胁描述，没有威胁时返回 null
     */
    private String checkJsonValue(JsonNode value, String path, int depth) {
        if (depth > MAX_JSON_DEPTH) {
            log.warn("JSON嵌套过深，跳过检测字段: {}", path);
            return null;
        }
        if (value == null || value.isNull() || value.isMissingNode()) {
            return null;
        }
        if (value.isTextual()) {
            String threat = detector.detectFieldThreat(path, value.asText(), config);
            if (threat != null) {
                return String.format("JSON字段 '%s' 中%s", path, threat);
            }
        } else if (value.isObject()) {
            for (Map.Entry<String, JsonNode> e : value.properties()) {
                if (detector.shouldExcludeParameter(e.getKey(), config)) continue;
                String p = path.isEmpty() ? e.getKey() : path + "." + e.getKey();
                String t = checkJsonValue(e.getValue(), p, depth + 1);
                if (t != null) return t;
            }
        } else if (value.isArray()) {
            for (int i = 0; i < value.size(); i++) {
                String t = checkJsonValue(value.get(i), path + "[" + i + "]", depth + 1);
                if (t != null) return t;
            }
        }
        return null;
    }

    /**
     * 检测表单请求体安全威胁。
     *
     * @param formStr 表单字符串
     * @return 威胁描述，没有威胁时返回 null
     */
    private String checkFormBody(String formStr) {
        for (String pair : formStr.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) {
                String key = kv[0];
                if (detector.shouldExcludeParameter(key, config)) continue;
                String threat = detector.detectFieldThreat(key, kv[1], config);
                if (threat != null) {
                    return String.format("表单字段 '%s' 中%s", key, threat);
                }
            }
        }
        return null;
    }

    /**
     * 写入安全检测失败响应。
     *
     * @param response HTTP 响应
     * @param message  拦截日志说明
     * @throws IOException 写响应异常
     */
    private void buildErrorResponse(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        BaseResult<JsonNode> result = BaseResultFactory.produceEmptyResult(Code.XSS_SQL_INJECTION);
        PrintWriter writer = response.getWriter();
        writer.write(OBJECT_MAPPER.writeValueAsString(result));
        writer.flush();
    }

    /**
     * 缓存请求体的HttpServletRequest包装类
     */
    private static class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {
        private final byte[] cachedBody;

        /**
         * 缓存请求体内容。
         *
         * @param request 原始请求
         * @throws IOException 读取请求体异常
         */
        public CachedBodyHttpServletRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.cachedBody = IoUtil.readBytes(request.getInputStream());
        }

        /**
         * 获取缓存的请求体。
         *
         * @return 请求体字节数组
         */
        public byte[] getCachedBody() {
            return cachedBody;
        }

        /**
         * 返回可重复读取的请求体输入流。
         *
         * @return Servlet 输入流
         */
        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream bis = new ByteArrayInputStream(cachedBody);
            return new ServletInputStream() {
                /**
                 * 判断请求体是否读取完成。
                 *
                 * @return 是否读取完成
                 */
                @Override
                public boolean isFinished() {
                    return bis.available() == 0;
                }

                /**
                 * 判断输入流是否可读。
                 *
                 * @return 是否可读
                 */
                @Override
                public boolean isReady() {
                    return true;
                }

                /**
                 * 设置异步读取监听器。
                 *
                 * @param readListener 读取监听器
                 */
                @Override
                public void setReadListener(ReadListener readListener) {
                }

                /**
                 * 读取一个字节。
                 *
                 * @return 字节值
                 */
                @Override
                public int read() {
                    return bis.read();
                }
            };
        }
    }
}
