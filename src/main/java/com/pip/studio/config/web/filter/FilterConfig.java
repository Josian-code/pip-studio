package com.pip.studio.config.web.filter;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.pip.studio.config.web.filter.xss2.XssAndSqlSecurityFilter;
import jakarta.annotation.Resource;
import jakarta.servlet.DispatcherType;

@Configuration
public class FilterConfig {

    @Resource
    private AuthFilter authFilter;

    @Resource
    private XssAndSqlSecurityFilter xssFilter;

    /**
     * 注册认证过滤器。
     *
     * @return 认证过滤器注册信息
     */
    @Bean
    public FilterRegistrationBean<AuthFilter> AuthFilter() {
        FilterRegistrationBean<AuthFilter> registration = new FilterRegistrationBean<>();
        // 过滤请求
        registration.setDispatcherTypes(DispatcherType.REQUEST);
        // 设置过滤器
        registration.setFilter(authFilter);
        // 配置过滤规则
        registration.addUrlPatterns("/*");
        // 配置过滤器名称
        registration.setName("authFilter");
        // 值越小，越靠前，此处设置为最后
        registration.setOrder(-1);
        return registration;
    }

    /**
     * 注册 XSS 和 SQL 注入安全过滤器。
     *
     * @return 安全过滤器注册信息
     */
    @Bean
    public FilterRegistrationBean<XssAndSqlSecurityFilter> XssFilter() {
        FilterRegistrationBean<XssAndSqlSecurityFilter> registration = new FilterRegistrationBean<>();
        // 过滤请求
        registration.setDispatcherTypes(DispatcherType.REQUEST);
        // 设置过滤器
        registration.setFilter(xssFilter);
        // 配置过滤规则
        registration.addUrlPatterns("/*");
        // 配置过滤器名称
        registration.setName("xssFilter");
        // XSS过滤器的优先级高于认证过滤器，设置更小的值
        registration.setOrder(-2);
        return registration;
    }
}
