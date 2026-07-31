package com.pip.studio.config.web.filter.xss2;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class XssAndSqlSecurityScannerTest {

    private final XssAndSqlSecurityScanner scanner = new XssAndSqlSecurityScanner();
    private final XssAndSqlSecurityConfig config = new XssAndSqlSecurityConfig();

    @Test
    void urlFieldsAllowNormalDoubleHyphensButStillRejectScriptProtocols() {
        String uefaUrl = "https://www.uefa.com/news/1000--statement-on-behalf-of-uefa";

        assertThat(scanner.detectFieldThreat("url", uefaUrl, config)).isNull();
        assertThat(scanner.detectFieldThreat("canonicalUrl", "javascript:alert(1)", config)).isNotNull();
        assertThat(scanner.detectFieldThreat("keyword", "' --", config)).isNotNull();
    }
}
