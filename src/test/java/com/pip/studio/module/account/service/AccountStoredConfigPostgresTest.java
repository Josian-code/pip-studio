package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.injector.DefaultSqlInjector;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.module.account.entity.TbAccountProfile;
import com.pip.studio.module.account.entity.TbPublishPreference;
import com.pip.studio.module.account.entity.TbWorkspaceCredential;
import com.pip.studio.module.account.mapper.TbAccountProfileMapper;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbPublishPreferenceMapper;
import com.pip.studio.module.account.mapper.TbWorkspaceCredentialMapper;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** 真实 PostgreSQL 验证账号各配置区域；仅 TEMP 表、pg_temp 搜索路径并最终回滚。 */
@EnabledIfSystemProperty(named = "account.storedConfig.postgres.enabled", matches = "true")
class AccountStoredConfigPostgresTest {
    @Test
    @Timeout(45)
    void recommendationMatchesFinishedTopicsAndPlatformTypesWithinWorkspace() throws Exception {
        var dataSource = new PooledDataSource("org.postgresql.Driver",
                System.getProperty("account.storedConfig.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                System.getProperty("account.storedConfig.db.user", "pip_studio"),
                System.getProperty("account.storedConfig.db.password", "pip_studio_dev"));
        try {
            var configuration = new MybatisConfiguration(new Environment(
                    "account-recommendation", new JdbcTransactionFactory(), dataSource));
            var path = Path.of("src/main/resources/mapper/TbPlatformAccountMapper.xml");
            try (var stream = Files.newInputStream(path)) {
                new XMLMapperBuilder(stream, configuration, path.toString(), configuration.getSqlFragments()).parse();
            }
            try (var session = new MybatisSqlSessionFactoryBuilder().build(configuration).openSession(false)) {
                try {
                    try (var statement = session.getConnection().createStatement()) {
                        statement.execute("SET LOCAL search_path = pg_temp");
                        statement.execute(Files.readString(Path.of("sql/account/01_schema.sql"))
                                .replace("CREATE TABLE IF NOT EXISTS", "CREATE TEMP TABLE IF NOT EXISTS")
                                .replaceAll("(?m)^(BEGIN|COMMIT);\\s*$", ""));
                        statement.execute("""
                                INSERT INTO tb_social_platform (f_id, f_platform_key, f_name, f_status, f_content_types_json)
                                VALUES (1, 'fixture', 'fixture', 'active', '["article","image"]');
                                INSERT INTO tb_platform_account (f_id, f_workspace_id, f_platform_key, f_account_name,
                                    f_domain, f_content_columns_json, f_ip_positioning, f_content_types_json, f_status, f_deleted)
                                VALUES
                                    (10, 100, 'fixture', 'topic', '', '["家庭烘焙"]', '', '["image"]', 'active', 0),
                                    (11, 100, 'fixture', 'topic-legacy-empty', '', '["家庭烘焙"]', '', '[]', 'active', 0),
                                    (12, 100, 'fixture', 'domain', '美食', '[]', '', '["image"]', 'active', 0),
                                    (13, 100, 'fixture', 'positioning', '', '[]', '烘焙教学', '["image"]', 'active', 0),
                                    (14, 100, 'fixture', 'generic', '', '["经验分享"]', '', '["image"]', 'active', 0),
                                    (15, 200, 'fixture', 'other-workspace', '美食', '["家庭烘焙"]', '', '["image"]', 'active', 0),
                                    (16, 100, 'fixture', 'deleted', '美食', '["家庭烘焙"]', '', '["image"]', 'active', 1),
                                    (17, 100, 'fixture', 'disabled', '美食', '["家庭烘焙"]', '', '["image"]', 'disabled', 0),
                                    (18, 100, 'fixture', 'legacy', '', 'legacy invalid json', '', '', 'active', 0)
                                """);
                    }
                    var mapper = session.getMapper(TbPlatformAccountMapper.class);
                    var empty = java.util.List.<String>of();
                    var result = mapper.selectRecommendationCandidates(100L, "image", empty, empty, empty,
                            "周末的美食记录：准备好工具和食材后开始家庭烘焙。", 101);
                    assertThat(result).extracting(com.pip.studio.module.account.entity.TbPlatformAccount::getId)
                            .containsExactly(11L, 10L, 12L);
                    assertThat(result.getFirst().getContentTypesJson()).isEqualTo("[]");
                    var positioning = mapper.selectRecommendationCandidates(100L, "image",
                            java.util.List.of("%教学%"), empty, empty, "", 101);
                    assertThat(positioning.getFirst().getId()).isEqualTo(13L);
                    assertThat(mapper.selectRecommendationCandidates(300L, null, empty, empty, empty, "", 101)).isEmpty();
                } finally {
                    session.rollback(true);
                }
            }
        } finally {
            dataSource.forceCloseAll();
        }
    }

    @Test
    @Timeout(45)
    void actualMapperHooksPreserveIdsIndependentVersionsCiphertextAndUnrelatedRegions() throws Exception {
        var dataSource = new PooledDataSource("org.postgresql.Driver",
                System.getProperty("account.storedConfig.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                System.getProperty("account.storedConfig.db.user", "pip_studio"),
                System.getProperty("account.storedConfig.db.password", "pip_studio_dev"));
        try {
            var configuration = new MybatisConfiguration(new Environment(
                    "account-stored-config", new JdbcTransactionFactory(), dataSource));
            GlobalConfigUtils.setGlobalConfig(configuration, new GlobalConfig()
                    .setDbConfig(new GlobalConfig.DbConfig().setLogicDeleteField("deleted")
                            .setLogicDeleteValue("1").setLogicNotDeleteValue("0"))
                    .setSqlInjector(new DefaultSqlInjector()));
            var interceptor = new MybatisPlusInterceptor();
            interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
            configuration.addInterceptor(interceptor);
            for (String name : new String[]{"TbAccountProfileMapper", "TbPublishPreferenceMapper",
                    "TbWorkspaceCredentialMapper", "TbPlatformAccountMapper"}) {
                var path = Path.of("src/main/resources/mapper/" + name + ".xml");
                try (var stream = Files.newInputStream(path)) {
                    new XMLMapperBuilder(stream, configuration, path.toString(), configuration.getSqlFragments()).parse();
                }
            }
            var sessionFactory = new MybatisSqlSessionFactoryBuilder().build(configuration);
            try (var session = sessionFactory.openSession(false)) {
                try {
                    try (var statement = session.getConnection().createStatement()) {
                        statement.execute("SET LOCAL search_path = pg_temp");
                        statement.execute(Files.readString(Path.of("sql/account/01_schema.sql"))
                                .replace("CREATE TABLE IF NOT EXISTS", "CREATE TEMP TABLE IF NOT EXISTS")
                                .replaceAll("(?m)^(BEGIN|COMMIT);\\s*$", ""));
                        statement.execute("""
                                INSERT INTO tb_platform_account
                                    (f_id, f_workspace_id, f_platform_key, f_account_name, f_version,
                                     f_connection_parameters_json, f_meta_json, f_credential_ref,
                                     f_publish_preference_json)
                                VALUES (200, 100, 'fixture', '测试账号', 17,
                                    '{"schemaVersion":1,"methodKey":"old","values":{},"secretFields":[],"credentialType":"fixture"}',
                                    '{"extension":"preserve"}', 'credential:fixture:200',
                                    '{"extension":{"keep":true}}')
                                """);
                    }
                    var profiles = session.getMapper(TbAccountProfileMapper.class);
                    var preferences = session.getMapper(TbPublishPreferenceMapper.class);
                    var credentials = session.getMapper(TbWorkspaceCredentialMapper.class);
                    var accounts = session.getMapper(TbPlatformAccountMapper.class);

                    var profile = new TbAccountProfile();
                    profile.setWorkspaceId(100L); profile.setPlatformAccountId(200L);
                    profile.setProfileVersion(7); profile.setProfileSchemaVersion(3);
                    profile.setProfileSource("userConfirmed"); profile.setLanguageTag("zh-CN");
                    profile.setIpPositioning("实操教程"); profile.setDomain("科技"); profile.setTopicsJson("[\"工具教程\"]");
                    profile.setAudience("初学者"); profile.setWritingPersona("讲解者");
                    profile.setStyleProfile("清晰"); profile.setVisualStyle("简洁"); profile.setContentTypesJson("[\"image\"]");
                    profile.setConstraintJson("{\"tone\":\"直接\",\"contentDefaults\":{\"image\":{\"imageCount\":3}}}");
                    profile.setMetaJson("{\"profileExtension\":\"keep\"}"); profile.setCreateUserId(7L);
                    assertThat(profiles.insert(profile)).isEqualTo(1);
                    assertThat(profile.getId()).isPositive();
                    var originalProfile = profiles.selectById(profile.getId());
                    assertThat(originalProfile.getVersion()).isZero();
                    assertThat(originalProfile.getProfileVersion()).isEqualTo(7);
                    assertThat(JsonPayloads.parseJson(originalProfile.getConstraintJson()).path("contentDefaults")
                            .path("image").path("imageCount").asInt()).isEqualTo(3);

                    var preference = new TbPublishPreference();
                    preference.setWorkspaceId(100L); preference.setPlatformAccountId(200L);
                    preference.setPublishMode("manual"); preference.setFrequencyRule("daily");
                    preference.setAutoPublishEnabled(false); preference.setRequireConfirmation(true);
                    preference.setRiskRuleJson("{}"); preference.setTimeWindowJson("[]");
                    preference.setMetaJson("{\"preferenceExtension\":\"keep\"}"); preference.setCreateUserId(7L);
                    assertThat(preferences.insert(preference)).isEqualTo(1);
                    assertThat(preference.getId()).isPositive();
                    var originalPreference = preferences.selectById(preference.getId());
                    assertThat(originalPreference.getVersion()).isZero();
                    assertThat(originalPreference.getRequireConfirmation()).isTrue();

                    var credential = new TbWorkspaceCredential();
                    credential.setWorkspaceId(100L); credential.setPlatformAccountId(200L);
                    credential.setCredentialRef("credential:fixture:200"); credential.setCredentialType("fixture-token");
                    credential.setCredentialName("测试密文"); credential.setSecretValue("gcm:v1:unchanged-ciphertext");
                    credential.setCipherFormat("aes256_gcm_v1"); credential.setKeyId("fixture-key");
                    credential.setStatus("active"); credential.setMetaJson("{\"originalAad\":\"unchanged\"}");
                    credential.setCreateUserId(7L);
                    assertThat(credentials.insert(credential)).isEqualTo(1);
                    assertThat(credential.getId()).isPositive();
                    var originalCredential = credentials.lockCredential(100L, credential.getCredentialRef());
                    assertThat(originalCredential.getVersion()).isZero();
                    assertThat(originalCredential.getSecretValue()).isEqualTo(credential.getSecretValue());
                    assertThat(originalCredential.getId()).isEqualTo(credential.getId());
                    assertThat(originalCredential.getPlatformAccountId()).isEqualTo(200L);
                    assertThat(originalCredential.getCredentialRef()).isEqualTo("credential:fixture:200");
                    assertThat(originalCredential.getCredentialType()).isEqualTo("fixture-token");
                    var metadata = credentials.storageMetadata(100L, credential.getCredentialRef());
                    assertThat(metadata.credentialId()).isEqualTo(credential.getId());
                    assertThat(metadata.hasValue()).isTrue();
                    assertThat(accounts.selectById(200L).getCredentialCipherJson()).isNull();
                    assertThat(accounts.lockAccount(100L, 200L, "active").getCredentialCipherJson()).isNull();

                    originalProfile.setProfileVersion(8); originalProfile.setAudience("工程师");
                    assertThat(profiles.updateById(originalProfile)).isEqualTo(1);
                    assertThat(originalProfile.getVersion()).isEqualTo(1L);
                    profile.setVersion(0L); profile.setAudience("过期覆盖");
                    assertThat(profiles.updateById(profile)).isZero();
                    assertThat(profiles.selectById(profile.getId()).getAudience()).isEqualTo("工程师");
                    assertThat(preferences.selectById(preference.getId()).getVersion()).isZero();
                    assertThat(credentials.selectById(credential.getId()).getVersion()).isZero();

                    originalPreference.setFrequencyRule("weekly");
                    assertThat(preferences.updateById(originalPreference)).isEqualTo(1);
                    assertThat(originalPreference.getVersion()).isEqualTo(1L);
                    preference.setVersion(0L); preference.setFrequencyRule("过期覆盖");
                    assertThat(preferences.updateById(preference)).isZero();
                    assertThat(preferences.selectById(preference.getId()).getFrequencyRule()).isEqualTo("weekly");
                    assertThat(profiles.selectById(profile.getId()).getVersion()).isEqualTo(1L);
                    assertThat(credentials.selectById(credential.getId()).getVersion()).isZero();

                    originalCredential.setLastMaintenanceCommandId(301L);
                    assertThat(credentials.updateById(originalCredential)).isEqualTo(1);
                    assertThat(originalCredential.getVersion()).isEqualTo(1L);
                    credential.setVersion(0L); credential.setSecretValue("must-not-overwrite");
                    assertThat(credentials.updateById(credential)).isZero();
                    var reread = credentials.selectById(credential.getId());
                    assertThat(reread.getSecretValue()).isEqualTo("gcm:v1:unchanged-ciphertext");
                    assertThat(reread.getMetaJson()).isEqualTo("{\"originalAad\":\"unchanged\"}");
                    assertThat(reread.getKeyId()).isEqualTo("fixture-key");
                    assertThat(reread.getLastMaintenanceCommandId()).isEqualTo(301L);
                    assertThat(credentials.selectList(Wrappers.<TbWorkspaceCredential>lambdaQuery()
                            .eq(TbWorkspaceCredential::getWorkspaceId, 100L))).hasSize(1);
                    assertThat(profiles.selectList(Wrappers.<TbAccountProfile>lambdaQuery()
                            .eq(TbAccountProfile::getPlatformAccountId, 200L))).hasSize(1);
                    assertThat(preferences.selectList(Wrappers.<TbPublishPreference>lambdaQuery()
                            .eq(TbPublishPreference::getPlatformAccountId, 200L))).hasSize(1);
                    try (var statement = session.getConnection().createStatement();
                         var rows = statement.executeQuery("""
                                 SELECT f_version, f_constraint_json::jsonb ? 'contentDefaults',
                                     f_content_defaults_json::jsonb #>> '{image,imageCount}', f_content_types_json,
                                     f_publish_preference_json::jsonb #>> '{extension,keep}',
                                     f_meta_json::jsonb ->> 'extension', f_connection_parameters_json::jsonb ->> 'methodKey'
                                 FROM tb_platform_account WHERE f_id = 200
                                 """)) {
                        assertThat(rows.next()).isTrue();
                        assertThat(rows.getLong(1)).isEqualTo(23L);
                        assertThat(rows.getBoolean(2)).isFalse();
                        assertThat(rows.getString(3)).isEqualTo("3");
                        assertThat(rows.getString(4)).isEqualTo("[\"image\"]");
                        assertThat(rows.getString(5)).isEqualTo("true");
                        assertThat(rows.getString(6)).isEqualTo("preserve");
                        assertThat(rows.getString(7)).isEqualTo("old");
                    }

                    // 历史未绑定凭据已通过迁移唯一引用校验；本地撤销仍须保留原NULL绑定与材料。
                    try (var statement = session.getConnection().createStatement()) {
                        statement.execute("""
                                INSERT INTO tb_platform_account
                                    (f_id, f_workspace_id, f_platform_key, f_account_name, f_version,
                                     f_credential_ref, f_credential_cipher_json)
                                VALUES (201, 100, 'fixture', '历史账号', 5, 'credential:fixture:201',
                                    '{"schemaVersion":1,"slots":{"credential:fixture:201":{
                                        "id":401,"workspaceId":100,"platformAccountId":null,
                                        "credentialRef":"credential:fixture:201","credentialType":"fixture-token",
                                        "credentialName":"历史凭据","secretValue":"legacy-unchanged-material",
                                        "cipherFormat":"legacy_plaintext","keyId":null,"lastMaintenanceCommandId":0,
                                        "status":"active","metaJson":"{}","version":4,"deleted":0,"refreshTime":0,
                                        "createUserId":7,"updateUserId":7,
                                        "createTime":"2026-10-01T00:00:00","updateTime":"2026-10-01T00:00:00"}}}')
                                """);
                    }
                    var owner = accounts.lockAccount(100L, 201L, "active");
                    var cipher = mock(CredentialCipher.class);
                    var credentialOwner = new WorkspaceCredentialService(credentials, accounts,
                            mock(PlatformAccountIdentityService.class), mock(WorkspaceService.class),
                            mock(AuditLogService.class), cipher);
                    credentialOwner.disconnect(WorkspaceRequestContext.builder()
                            .workspaceId(100L).operatorUserId(7L).build(), owner);
                    var disconnected = credentials.lockCredential(100L, "credential:fixture:201");
                    assertThat(disconnected.getId()).isEqualTo(401L);
                    assertThat(disconnected.getPlatformAccountId()).isNull();
                    assertThat(disconnected.getCredentialRef()).isEqualTo("credential:fixture:201");
                    assertThat(disconnected.getSecretValue()).isEqualTo("legacy-unchanged-material");
                    assertThat(disconnected.getCipherFormat()).isEqualTo("legacy_plaintext");
                    assertThat(disconnected.getKeyId()).isNull();
                    assertThat(disconnected.getStatus()).isEqualTo("revoked");
                    assertThat(disconnected.getVersion()).isEqualTo(5L);
                    assertThat(owner.getVersion()).isEqualTo(6L);
                    owner.setAuthStatus("revoked"); owner.setCredentialRef(null);
                    assertThat(accounts.updateById(owner)).isEqualTo(1);
                    assertThat(accounts.selectById(201L).getVersion()).isEqualTo(7L);
                    assertThat(credentials.selectById(401L).getPlatformAccountId()).isNull();
                    assertThat(credentials.selectById(401L).getSecretValue()).isEqualTo("legacy-unchanged-material");
                    verifyNoInteractions(cipher);
                } finally {
                    session.rollback(true);
                }
            }
        } finally {
            dataSource.forceCloseAll();
        }
    }
}
