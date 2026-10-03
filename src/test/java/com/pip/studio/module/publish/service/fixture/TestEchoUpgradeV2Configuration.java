package com.pip.studio.module.publish.service.fixture;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.account.service.AccountProtocolCredentialService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.external.publish.testecho.client.TestEchoProtocolClient;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.service.PublishArticleProjectionService;
import com.pip.studio.module.publish.service.PublishProtocolExecutionService;
import com.pip.studio.module.publish.service.adapter.PublishAdapterDefinition;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutor;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjector;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** 顺序部署资产的真正v2代码配置；同一上下文不注册同键v1/v2，不进入生产classpath。 */
@Configuration(proxyBeanMethods = false)
@Profile("test & ownerflow & echo_upgrade_v2 & !prod")
public class TestEchoUpgradeV2Configuration {
    private final TestEchoProtocolConfiguration protocol = new TestEchoProtocolConfiguration();

    @Bean
    TestEchoProtocolClient testEchoProtocolClient(ObjectMapper mapper, PlatformProtocolEndpointRegistry endpoints) {
        return protocol.testEchoProtocolClient(mapper, endpoints);
    }

    @Bean
    AccountConnectionClient testEchoConnectionClient(TestEchoProtocolClient client) {
        return protocol.testEchoConnectionClient(client);
    }

    @Bean
    PublishAdapterDefinition testEchoAdapterDefinition() { return protocol.adapterDefinitionForVersion(2); }

    @Bean
    PublishPackageProjector testEchoProjector(PublishArticleProjectionService projection, ObjectMapper mapper) {
        return protocol.testEchoProjector(projection, mapper);
    }

    @Bean
    PublishDeliveryExecutor testEchoExecutor(ObjectMapper mapper, AccountProtocolCredentialService credentials,
            PublishProtocolExecutionService execution, ImmutableImageService images, TestEchoProtocolClient client) {
        return new TestEchoDeliveryExecutor(mapper, credentials, execution, images, client, 2);
    }
}
