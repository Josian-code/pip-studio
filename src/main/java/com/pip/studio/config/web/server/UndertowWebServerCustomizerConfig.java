package com.pip.studio.config.web.server;

import io.undertow.server.HandlerWrapper;
import io.undertow.server.HttpHandler;
import io.undertow.server.handlers.DisallowedMethodsHandler;
import io.undertow.util.HttpString;
import org.springframework.boot.web.embedded.undertow.UndertowServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Configuration;

/**
 * 因为安全原因，需要禁用Spring Boot内置Web服务器Undertow的HTTP TRACE/TRACK方法
 */
@Configuration
public class UndertowWebServerCustomizerConfig implements WebServerFactoryCustomizer<UndertowServletWebServerFactory> {

    /**
     * 定制 Undertow 禁用不允许的 HTTP 方法。
     *
     * @param factory Undertow 服务工厂
     */
    @Override
    public void customize(UndertowServletWebServerFactory factory) {
        factory.addDeploymentInfoCustomizers(deploymentInfo -> {
            deploymentInfo.addInitialHandlerChainWrapper(new HandlerWrapper() {
                /**
                 * 包装 Undertow 处理器并拦截不允许的 HTTP 方法。
                 *
                 * @param handler 原始处理器
                 * @return 包装后的处理器
                 */
                @Override
                public HttpHandler wrap(HttpHandler handler) {
                    HttpString[] disallowedHttpMethods = {HttpString.tryFromString("TRACE"),
                            HttpString.tryFromString("TRACK"),
                            HttpString.tryFromString("HEAD"),
                            HttpString.tryFromString("OPTIONS"),
                            HttpString.tryFromString("PUT")};
                    return new DisallowedMethodsHandler(handler, disallowedHttpMethods);
                }
            });
        });
    }
}
