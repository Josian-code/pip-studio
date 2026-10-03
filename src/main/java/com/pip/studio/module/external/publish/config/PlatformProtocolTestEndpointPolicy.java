package com.pip.studio.module.external.publish.config;

import java.net.URI;

/** 仅由 test 源集配置提供的本地假供应商许可；生产和 test+prod 一律不使用该例外。 */
public interface PlatformProtocolTestEndpointPolicy {
    /** 仅认可测试配置中显式声明的 profile/地址，不通过测试命名自动放行。 */
    boolean allows(String profileKey, URI baseUri);
}
