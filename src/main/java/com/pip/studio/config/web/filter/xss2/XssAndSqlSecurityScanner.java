package com.pip.studio.config.web.filter.xss2;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
public class XssAndSqlSecurityScanner {

    /**
     * XSS 攻击载荷匹配规则，覆盖常见事件、标签、脚本协议和注释。
     */
    private static final Pattern XSS_PATTERN = Pattern.compile(
            "(?i)(" +
                    "<script\\b|</script|" +
                    "javascript:|vbscript:|data:text/html|" +
                    "\\bon\\w+\\s*=|" +
                    "eval\\s*\\(|alert\\s*\\(|confirm\\s*\\(|prompt\\s*\\(|" +
                    "document\\.(?:cookie|write|location|domain)|" +
                    "window\\.(?:location|open|history|navigator)|" +
                    "expression\\(|@import|" +
                    "<!--|-->" +
                    "|<\\?|\\?>" +
                    "|<\\w+\\s[^>]*=(?:\"|')[^\"']*(?:javascript:|data:text/html)[^\"']*" +
                    ")", Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    /**
     * SQL 注入攻击载荷匹配规则，覆盖常见攻击载荷、注释、函数和关键字组合。
     */
    private static final Pattern SQL_INJECTION_PATTERN = Pattern.compile(
            "(?i)(" +
                    "\\b(select\\s+.*?\\bfrom\\b|" +
                    "union\\s+(all\\s+)?select\\b|" +
                    "insert\\s+into\\b|" +
                    "delete\\s+from\\b|" +
                    "update\\s+\\w+\\s+set\\b|" +
                    "drop\\s+(table|database)\\b|" +
                    "create\\s+table\\b|" +
                    "alter\\s+table\\b|" +
                    "truncate\\s+table\\b|" +
                    "exec\\s*\\(|" +
                    "execute\\s*\\(|" +
                    "declare\\s+\\w+|" +
                    "xp_cmdshell\\b|" +
                    "sp_\\w+|" +
                    "waitfor\\s+delay\\b|" +
                    "benchmark\\s*\\(|" +
                    "sleep\\s*\\(|" +
                    "\\bgroup\\s+by\\b|" +          // 加 \b 防止误匹配 group-by
                    "\\border\\s+by\\b|" +          // 加 \b 防止误匹配 order: 1
                    "having\\s+\\w+|" +
                    "\\bchar\\s*\\(|" +
                    "\\bchr\\s*\\()" +
                    "|'\\s*(or|and)\\s+'1'\\s*=\\s*'1|" +
                    "\"\\s*(or|and)\\s+\"1\"\\s*=\\s*\"1|" +
                    "\\b(or|and)\\s+1\\s*=\\s*1\\b|" +
                    "'\\s*--|\"\\s*--|;\\s*--|\\)\\s*--|" +
                    "/\\*.*?\\*/" +
                    ")",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    /**
     * 检测输入值中的 XSS 或 SQL 注入威胁。
     *
     * @param value  待检测内容
     * @param config 安全配置
     * @return 威胁描述，没有威胁时返回 null
     */
    public String detectThreat(String value, XssAndSqlSecurityConfig config) {
        if (!StringUtils.hasText(value)) return null;
        if (config.getEnableXssDetection()) {
            String xss = detectXss(value, config);
            if (xss != null) return xss;
        }
        if (config.getEnableSqlInjectionDetection()) {
            String sql = detectSqlInjection(value, config);
            if (sql != null) return sql;
        }
        return null;
    }

    /**
     * URL 字段允许正常链接语法，只执行 XSS 和危险协议检查；数据库访问仍使用参数绑定。
     */
    public String detectFieldThreat(String fieldName, String value, XssAndSqlSecurityConfig config) {
        return isUrlField(fieldName) ? detectXss(value, config) : detectThreat(value, config);
    }

    /**
     * 检测输入值中的 XSS 威胁。
     *
     * @param value  待检测内容
     * @param config 安全配置
     * @return 威胁描述，没有威胁时返回 null
     */
    public String detectXss(String value, XssAndSqlSecurityConfig config) {
        if (!config.getEnableXssDetection()) return null;
        String decodedValue = urlDecode(value);
        String lowerValue = decodedValue.toLowerCase();

        Set<String> xssKeywords = config.getXssKeywordsSet();
        for (String keyword : xssKeywords) {
            if (lowerValue.contains(keyword)) {
                String maskedValue = truncateAndMask(value, 80); // 显示更多上下文便于排查
                log.warn("检测到XSS关键词: '{}'，出现在值中: {}", keyword, maskedValue);
                return "检测到XSS攻击特征: 包含关键词 '" + keyword + "'";
            }
        }

        Matcher matcher = XSS_PATTERN.matcher(lowerValue);
        if (matcher.find()) {
            String matched = matcher.group();
            log.warn("检测到XSS正则特征，匹配内容: '{}', 原始值: {}",
                    matched, truncateAndMask(value, 80));
            return "检测到XSS攻击特征: 匹配到 '" + matched + "'";
        }
        return null;
    }

    /**
     * 检测输入值中的 SQL 注入威胁。
     *
     * @param value  待检测内容
     * @param config 安全配置
     * @return 威胁描述，没有威胁时返回 null
     */
    public String detectSqlInjection(String value, XssAndSqlSecurityConfig config) {
        if (!config.getEnableSqlInjectionDetection() || !StringUtils.hasText(value)) return null;
        if (value.matches("^\\d+$")) return null; // 跳过纯数字

        String decodedValue = urlDecode(value);
        String lowerValue = decodedValue.toLowerCase();

        Set<String> sqlKeywords = config.getSqlInjectionKeywordsSet();
        // 1. 关键词匹配：明确记录命中的关键词
        for (String keyword : sqlKeywords) {
            if (lowerValue.contains(keyword)) {
                String maskedValue = truncateAndMask(value, 80);
                log.warn("检测到SQL注入关键词: '{}'，出现在值中: {}", keyword, maskedValue);
                return "检测到SQL注入特征: 包含关键词 '" + keyword + "'";
            }
        }

        // 2. 正则匹配：提取实际匹配到的子串
        Matcher matcher = SQL_INJECTION_PATTERN.matcher(lowerValue);
        if (matcher.find()) {
            String matchedText = matcher.group();
            String maskedValue = truncateAndMask(value, 80);
            log.warn("检测到SQL注入正则特征，匹配内容: '{}', 原始值: {}", matchedText, maskedValue);
            return "检测到SQL注入特征: 匹配到 '" + matchedText + "'";
        }
        return null;
    }

    /**
     * 判断参数名是否应跳过安全检测。
     *
     * @param paramName 参数名
     * @param config    安全配置
     * @return 是否跳过
     */
    public boolean shouldExcludeParameter(String paramName, XssAndSqlSecurityConfig config) {
        if (!StringUtils.hasText(paramName)) return false;
        return config.getExcludeParameterNamesSet().contains(paramName.toLowerCase());
    }

    private boolean isUrlField(String fieldName) {
        String normalized = fieldName == null
                ? ""
                : fieldName.toLowerCase().replaceAll("\\[\\d+\\]", "");
        int separator = normalized.lastIndexOf('.');
        String leaf = separator >= 0 ? normalized.substring(separator + 1) : normalized;
        return leaf.endsWith("url") || leaf.endsWith("uri") || "href".equals(leaf);
    }

    /**
     * 对输入内容进行重复 URL 解码。
     *
     * @param value 原始内容
     * @return 解码后的内容
     */
    private String urlDecode(String value) {
        if (value == null) return null;
        String decoded = value;
        try {
            String prev;
            do {
                prev = decoded;
                decoded = URLDecoder.decode(prev, StandardCharsets.UTF_8.name());
            } while (!decoded.equals(prev));
        } catch (Exception e) {
            log.debug("URL解码失败: {}", truncateAndMask(value, 30));
            return value;
        }
        return decoded;
    }

    /**
     * 截断并遮蔽日志中的敏感长文本。
     *
     * @param str       原始文本
     * @param maxLength 最大长度
     * @return 遮蔽后的文本
     */
    private String truncateAndMask(String str, int maxLength) {
        if (str == null) return "null";
        String truncated = str.length() > maxLength ? str.substring(0, maxLength) + "..." : str;
        if (truncated.length() > 10) {
            return truncated.substring(0, 3) + "***" + truncated.substring(truncated.length() - 3);
        }
        return truncated;
    }
}
