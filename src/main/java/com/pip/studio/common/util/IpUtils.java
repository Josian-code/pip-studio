package com.pip.studio.common.util;


import jakarta.servlet.http.HttpServletRequest;

public class IpUtils {

    /**
     * 从请求头和连接信息中提取客户端 IP。
     *
     * @param request HTTP 请求
     * @return 客户端 IP
     */
    public static String getClientIp(HttpServletRequest request) {
        String ip = "127.0.0.1";
        try {
            // 按优先顺序依次检查常见代理头
            String[] headerNames = {
                    "X-Forwarded-For",
                    "Proxy-Client-IP",
                    "WL-Proxy-Client-IP",
                    "HTTP_CLIENT_IP",
                    "HTTP_X_FORWARDED_FOR"
            };

            for (String header : headerNames) {
                String value = request.getHeader(header);
                if (value != null && !value.isEmpty() && !"unknown".equalsIgnoreCase(value)) {
                    ip = value.split(",")[0].trim(); // 多层代理时取第一个
                    break;
                }
            }

            if (ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
                ip = request.getRemoteAddr(); // 直接取连接 IP（最后兜底）
            }
        } catch (Exception e) {
            ip = "127.0.0.1";
        }
        return ip;
    }
}
