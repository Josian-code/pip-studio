package com.pip.studio.config.web.filter.xss2;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Data
@Component
@ConfigurationProperties(prefix = "security.xss")
public class XssAndSqlSecurityConfig {

    private Boolean enabled = false;
    private Boolean checkUrlParameters = true;
    private Boolean checkHeaders = true;
    private Boolean checkRequestBody = true;
    private Boolean enableXssDetection = true;
    private Boolean enableSqlInjectionDetection = true;

    private List<String> includeUrlPatterns = Arrays.asList("/**");
    private List<String> excludeUrlPatterns = Arrays.asList();
    private List<String> excludeParameterNames = Arrays.asList();

    private List<String> xssKeywords = Arrays.asList("<script", "</script", "javascript:", "onerror", "onload");
    private List<String> sqlInjectionKeywords = Arrays.asList("--", "/*", "*/", "@@", "@");

    /**
     * 获取小写化后的 XSS 关键词集合。
     *
     * @return XSS 关键词集合
     */
    public Set<String> getXssKeywordsSet() {
        Set<String> set = new HashSet<>();
        for (String keyword : xssKeywords) {
            set.add(keyword.toLowerCase());
        }
        return set;
    }

    /**
     * 获取小写化后的 SQL 注入关键词集合。
     *
     * @return SQL 注入关键词集合
     */
    public Set<String> getSqlInjectionKeywordsSet() {
        Set<String> set = new HashSet<>();
        for (String keyword : sqlInjectionKeywords) {
            set.add(keyword.toLowerCase());
        }
        return set;
    }

    /**
     * 获取小写化后的排除参数名集合。
     *
     * @return 排除参数名集合
     */
    public Set<String> getExcludeParameterNamesSet() {
        Set<String> set = new HashSet<>();
        for (String name : excludeParameterNames) {
            set.add(name.toLowerCase());
        }
        return set;
    }
}
