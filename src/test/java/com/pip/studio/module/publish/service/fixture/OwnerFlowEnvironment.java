package com.pip.studio.module.publish.service.fixture;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.config.security.CredentialEncryptionProperties;
import com.pip.studio.module.external.publish.config.PlatformProtocolTestEndpointPolicy;
import com.pip.studio.module.external.publish.testecho.client.TestEchoProtocolClient;
import com.pip.studio.module.external.publish.testecho.fixture.TestEchoSupplier;
import com.pip.studio.module.external.publish.testreview.client.TestReviewProtocolClient;
import com.pip.studio.module.external.publish.testreview.fixture.TestReviewSupplier;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.FileSystemResource;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** 真实 Owner 资产的测试前置：缺配置即拒绝，在任何连接池/消费者创建之前核对隔离环境。 */
public final class OwnerFlowEnvironment implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    private final java.util.function.Supplier<TestEchoSupplier> sharedSupplier;

    public OwnerFlowEnvironment() { this(null); }

    /** 顺序升级资产复用同一隔离HTTP供应商，避免将端点变化混入适配版本变化。 */
    OwnerFlowEnvironment(java.util.function.Supplier<TestEchoSupplier> sharedSupplier) { this.sharedSupplier = sharedSupplier; }
    /** 仅测试读取的显式外部配置路径，不是产品运行开关。 */
    public static final String CONFIG_PROPERTY = "pip.ownerflow.config";
    /** 测试部署端点引用，地址由本次本地供应商生成，不从配置文件接收。 */
    public static final String ENDPOINT_PROFILE = "test_echo_ownerflow";
    /** 同协议新规则绑定专用profile，仅指向本次alternate供应商实际URI。 */
    public static final String ALTERNATE_ENDPOINT_PROFILE = "test_echo_ownerflow_alternate";
    /** 异构投稿的独立受控端点，不能复用Echo地址查询。 */
    public static final String REVIEW_ENDPOINT_PROFILE = "test_review_ownerflow";

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        var environment = context.getEnvironment();
        var profiles = Set.copyOf(Arrays.asList(environment.getActiveProfiles()));
        if (!profiles.containsAll(Set.of("test", "ownerflow")) || profiles.contains("dev") || profiles.contains("prod")) {
            throw invalid("profiles");
        }
        String location = environment.getProperty(CONFIG_PROPERTY);
        if (location == null || location.isBlank()) throw invalid(CONFIG_PROPERTY);
        Path file = Path.of(location);
        if (!file.isAbsolute() || !Files.isRegularFile(file)) throw invalid(CONFIG_PROPERTY);
        try {
            var sources = new YamlPropertySourceLoader().load("ownerflow-explicit", new FileSystemResource(file));
            if (sources.size() != 1) throw invalid("single configuration document");
            environment.getPropertySources().addFirst(sources.getFirst());
            for (String forbidden : Set.of("spring.profiles.active", "spring.profiles.include", "spring.config.import",
                    "spring.config.location", "spring.config.additional-location")) {
                if (sources.getFirst().containsProperty(forbidden)) throw invalid(forbidden);
            }
            String namespace = required(environment, "pip.ownerflow.namespace");
            if (!namespace.matches("[a-z0-9]{8,32}")) throw invalid("namespace");
            URI database = URI.create(required(environment, "spring.datasource.url").replaceFirst("^jdbc:", ""));
            requireLocal(database, Set.of("postgresql"));
            if (!database.getPath().equals("/pip_ownerflow_" + namespace)) throw invalid("database namespace");
            required(environment, "spring.datasource.username");
            required(environment, "spring.datasource.password");
            if (!"true".equals(required(environment, "redisson.enabled"))
                    || !"false".equals(required(environment, "redisson.enable-cluster"))
                    || !"true".equals(required(environment, "pip.ownerflow.redis-dedicated"))) throw invalid("dedicated Redis");
            requireLocal(URI.create(required(environment, "redisson.master")), Set.of("redis", "rediss"));
            int redisDatabase = Integer.parseInt(required(environment, "redisson.database"));
            if (redisDatabase < 1) throw invalid("Redis database");
            requireLocal(URI.create(required(environment, "minio.url")), Set.of("http", "https"));
            requireLocal(URI.create(required(environment, "minio.public-url")), Set.of("http", "https"));
            required(environment, "minio.access-key");
            required(environment, "minio.secret-key");
            if (!required(environment, "minio.bucket").equals("pip-ownerflow-" + namespace)
                    || !required(environment, "minio.evidence-bucket").equals("pip-ownerflow-" + namespace + "-evidence")) {
                throw invalid("MinIO namespaces");
            }
            String keyId = required(environment, "pip-studio.credential-encryption.active-key-id");
            var encryption = new CredentialEncryptionProperties();
            encryption.setActiveKeyId(keyId);
            encryption.setKeys(Map.of(keyId, required(environment, "pip-studio.credential-encryption.keys." + keyId)));
            new CredentialCipher(encryption).activeKeyId();

            // 先完成隔离核对，再启动本次供应商；Spring失败/关闭时也释放监听端口。
            var supplier = sharedSupplier == null ? new TestEchoSupplier(new ObjectMapper()) : sharedSupplier.get();
            var factory = (DefaultListableBeanFactory) context.getBeanFactory();
            factory.registerSingleton("ownerFlowSupplier", supplier);
            if (sharedSupplier == null) factory.registerDisposableBean("ownerFlowSupplier", supplier::close);
            var alternateSupplier = new TestEchoSupplier(new ObjectMapper());
            factory.registerSingleton("ownerFlowAlternateSupplier", alternateSupplier);
            factory.registerDisposableBean("ownerFlowAlternateSupplier", alternateSupplier::close);
            String reviewSigningSecret = java.util.UUID.randomUUID().toString() + java.util.UUID.randomUUID();
            var reviewSupplier = new TestReviewSupplier(new ObjectMapper(), reviewSigningSecret);
            factory.registerSingleton("ownerFlowReviewSupplier", reviewSupplier);
            factory.registerDisposableBean("ownerFlowReviewSupplier", reviewSupplier::close);
            factory.registerSingleton("ownerFlowEndpointPolicy", (PlatformProtocolTestEndpointPolicy)
                    (profile, uri) -> ENDPOINT_PROFILE.equals(profile)
                            && (supplier.baseUri().equals(uri) || alternateSupplier.baseUri().equals(uri))
                            || ALTERNATE_ENDPOINT_PROFILE.equals(profile) && alternateSupplier.baseUri().equals(uri)
                            || REVIEW_ENDPOINT_PROFILE.equals(profile) && reviewSupplier.baseUri().equals(uri));
            var enforced = new LinkedHashMap<String, Object>();
            String prefix = "pip.platform-protocol.endpoints." + ENDPOINT_PROFILE + ".";
            enforced.put(prefix + "profile-key", ENDPOINT_PROFILE);
            enforced.put(prefix + "protocol-key", TestEchoProtocolClient.PROTOCOL_KEY);
            enforced.put(prefix + "contract-version", TestEchoProtocolClient.CONTRACT_VERSION);
            enforced.put(prefix + "base-uri", supplier.baseUri().toString());
            enforced.put(prefix + "allowed-path-prefixes[0]", TestEchoProtocolClient.PATH_PREFIX);
            enforced.put(prefix + "enabled", true);
            String alternatePrefix = "pip.platform-protocol.endpoints." + ALTERNATE_ENDPOINT_PROFILE + ".";
            enforced.put(alternatePrefix + "profile-key", ALTERNATE_ENDPOINT_PROFILE);
            enforced.put(alternatePrefix + "protocol-key", TestEchoProtocolClient.PROTOCOL_KEY);
            enforced.put(alternatePrefix + "contract-version", TestEchoProtocolClient.CONTRACT_VERSION);
            enforced.put(alternatePrefix + "base-uri", alternateSupplier.baseUri().toString());
            enforced.put(alternatePrefix + "allowed-path-prefixes[0]", TestEchoProtocolClient.PATH_PREFIX);
            enforced.put(alternatePrefix + "enabled", true);
            String reviewPrefix = "pip.platform-protocol.endpoints." + REVIEW_ENDPOINT_PROFILE + ".";
            enforced.put(reviewPrefix + "profile-key", REVIEW_ENDPOINT_PROFILE);
            enforced.put(reviewPrefix + "protocol-key", TestReviewProtocolClient.PROTOCOL_KEY);
            enforced.put(reviewPrefix + "contract-version", TestReviewProtocolClient.CONTRACT_VERSION);
            enforced.put(reviewPrefix + "base-uri", reviewSupplier.baseUri().toString());
            enforced.put(reviewPrefix + "allowed-path-prefixes[0]", TestReviewProtocolClient.PATH_PREFIX);
            enforced.put(reviewPrefix + "enabled", true);
            enforced.put("pip.test-review.callback-secret", reviewSigningSecret);
            enforced.put("spring.sql.init.mode", "never");
            enforced.put("spring.flyway.enabled", false);
            enforced.put("spring.liquibase.enabled", false);
            environment.getPropertySources().addFirst(new MapPropertySource("ownerflow-controlled", enforced));
        } catch (Exception exception) {
            // 配置或密钥值及原第三方异常不得被拼接到启动错误中。
            throw invalid("configuration validation");
        }
    }

    private static String required(org.springframework.core.env.Environment environment, String key) {
        String value = environment.getProperty(key);
        if (value == null || value.isBlank() || value.contains("${")) throw invalid(key);
        return value;
    }

    private static void requireLocal(URI uri, Set<String> schemes) {
        if (!schemes.contains(uri.getScheme()) || !Set.of("127.0.0.1", "localhost").contains(uri.getHost())
                || uri.getPort() < 1 || uri.getPort() > 65535 || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null) throw invalid("local endpoint");
    }

    private static IllegalStateException invalid(String field) {
        return new IllegalStateException("OwnerFlow requires an explicit isolated test environment: " + field);
    }
}
