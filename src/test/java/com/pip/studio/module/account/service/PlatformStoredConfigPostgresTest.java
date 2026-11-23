package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.injector.DefaultSqlInjector;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.module.account.entity.TbPlatformApplication;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.mapper.TbPlatformApplicationMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实 PostgreSQL 验证平台集合 SQL。仅使用当前连接的 TEMP 表并最终回滚；
 * 不读取或修改 public 中的平台、账号、凭据及发布数据。
 */
@EnabledIfSystemProperty(named = "account.storedConfig.postgres.enabled", matches = "true")
class PlatformStoredConfigPostgresTest {
    @Test
    @Timeout(45)
    void unifiedDirectorySeeds41EntriesWithoutOverwritingExistingConfiguration() throws Exception {
        var seed = Files.readString(Path.of("sql/account/02_init_data.sql"));
        var directory = seed.substring(seed.indexOf("-- BEGIN UNIFIED SOCIAL PLATFORM DIRECTORY"),
                seed.indexOf("-- END UNIFIED SOCIAL PLATFORM DIRECTORY"));
        try (var connection = java.sql.DriverManager.getConnection(
                System.getProperty("account.storedConfig.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                System.getProperty("account.storedConfig.db.user", "pip_studio"),
                System.getProperty("account.storedConfig.db.password", "pip_studio_dev"))) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("""
                        SET LOCAL search_path = pg_temp;
                        CREATE TEMP TABLE tb_social_platform (LIKE public.tb_social_platform INCLUDING ALL) ON COMMIT DROP;
                        CREATE TEMP TABLE tb_platform_account (f_platform_key text) ON COMMIT DROP;
                        INSERT INTO tb_social_platform (f_id, f_platform_key, f_name, f_logo_url, f_sort_order,
                            f_allow_prepare, f_allow_submit, f_connection_config_json, f_publish_config_json)
                        VALUES (1, 'wechat_mp', '管理员自定义名称', 'custom.png', 7, true, true,
                            '{"schemaVersion":1,"methods":[]}', '{"custom":"preserve"}');
                        INSERT INTO tb_social_platform (f_id, f_platform_key, f_name)
                        VALUES (1101000000002505, 'wechat_channels', '微信视频号');
                        CREATE TEMP TABLE original AS SELECT * FROM tb_social_platform WHERE f_id = 1;
                        """);
                statement.execute(directory);
                statement.execute("""
                        DO $$ BEGIN
                            ASSERT (SELECT count(*) = 41 FROM tb_social_platform WHERE f_deleted = 0), 'expected 41 entries';
                            ASSERT NOT EXISTS (SELECT 1 FROM tb_social_platform WHERE f_platform_key !~ '^[a-z][a-z0-9_]{0,63}$'), 'keys must be valid';
                            ASSERT NOT EXISTS (SELECT * FROM tb_social_platform WHERE f_id = 1 EXCEPT SELECT * FROM original), 'custom configuration must survive';
                            ASSERT NOT EXISTS (SELECT 1 FROM tb_social_platform WHERE f_id <> 1
                                AND f_deleted = 0 AND (f_allow_prepare OR f_allow_submit OR NOT f_allow_add_account)), 'new entries only allow recording';
                            ASSERT (SELECT f_deleted = 1 FROM tb_social_platform WHERE f_platform_key = 'wechat_channels'), 'unused legacy seed is retired';
                        END $$;
                        CREATE TEMP TABLE after_first AS SELECT * FROM tb_social_platform;
                        """);
                statement.execute(directory);
                statement.execute("""
                        DO $$ BEGIN
                            ASSERT NOT EXISTS (SELECT * FROM tb_social_platform EXCEPT SELECT * FROM after_first), 'seed must be idempotent';
                        END $$;
                        UPDATE tb_social_platform SET f_deleted = 0 WHERE f_platform_key = 'wechat_channels';
                        INSERT INTO tb_platform_account VALUES ('wechat_channels');
                        """);
                statement.execute(directory);
                statement.execute("""
                        DO $$ BEGIN
                            ASSERT (SELECT f_deleted = 0 FROM tb_social_platform WHERE f_platform_key = 'wechat_channels'), 'used legacy platform must survive';
                        END $$;
                        """);
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    @Timeout(45)
    void seedCleanupOnlyRemovesKnownLegacyParametersAndIsIdempotent() throws Exception {
        var seed = Files.readString(Path.of("sql/account/02_init_data.sql"));
        var cleanup = seed.substring(seed.indexOf("-- 旧账号参数种子校正："),
                seed.indexOf("-- 场景及应用配置原位放入平台行；"));
        var setup = """
                BEGIN;
                SET LOCAL search_path = pg_temp;
                CREATE TEMP TABLE tb_social_platform (
                    f_id bigint PRIMARY KEY, f_platform_key text, f_deleted integer DEFAULT 0,
                    f_version bigint DEFAULT 17, f_connection_config_version bigint DEFAULT 5,
                    f_connection_config_json text, f_update_time timestamp DEFAULT CURRENT_TIMESTAMP
                ) ON COMMIT DROP;
                INSERT INTO tb_social_platform (f_id, f_platform_key, f_connection_config_json) VALUES
                (1, 'bilibili', '{"schemaVersion":1,"methods":[{"key":"oauth","type":"oauth",
                    "displayName":"前往平台授权","guide":{"steps":["保留指引"]},"fields":[
                    {"key":"externalAccountId","label":"已有平台账号 ID","inputType":"text","required":false,"secret":false,"maxLength":255,"options":[]},
                    {"key":"accessToken","label":"已有 Access Token","inputType":"password","required":false,"secret":true,"maxLength":4096,"options":[]},
                    {"key":"refreshToken","label":"已有 Refresh Token（可选）","inputType":"password","required":false,"secret":true,"maxLength":4096,"options":[]}]}]}');
                INSERT INTO tb_social_platform (f_id, f_platform_key, f_connection_config_json)
                SELECT variant.id, CASE WHEN variant.id = 7 THEN 'custom_platform' ELSE 'douyin' END,
                    (f_connection_config_json::jsonb || '{}'::jsonb)::text
                FROM tb_social_platform CROSS JOIN generate_series(2, 9) variant(id);
                UPDATE tb_social_platform SET f_connection_config_json = jsonb_set(f_connection_config_json::jsonb,
                    '{methods,0,fields,0,required}', 'true')::text WHERE f_id = 2;
                UPDATE tb_social_platform SET f_connection_config_json = jsonb_set(f_connection_config_json::jsonb,
                    '{methods,0,strategyKey}', '"custom_connector"')::text WHERE f_id = 3;
                UPDATE tb_social_platform SET f_connection_config_json = jsonb_set(f_connection_config_json::jsonb,
                    '{schemaVersion}', '2')::text WHERE f_id = 4;
                UPDATE tb_social_platform SET f_connection_config_json = jsonb_set(f_connection_config_json::jsonb,
                    '{methods,0,key}', '"custom_method"')::text WHERE f_id = 5;
                UPDATE tb_social_platform SET f_deleted = 1 WHERE f_id = 6;
                UPDATE tb_social_platform SET f_connection_config_json = jsonb_set(f_connection_config_json::jsonb,
                    '{methods}', jsonb_build_array(
                        jsonb_build_object('key','qrcode','type','qrcode','fields',jsonb_build_array(f_connection_config_json::jsonb #> '{methods,0,fields,0}')),
                        jsonb_build_object('key','localSession','type','localSession','fields',jsonb_build_array(f_connection_config_json::jsonb #> '{methods,0,fields,0}')),
                        jsonb_build_object('key','custom','type','token','fields',jsonb_build_array(f_connection_config_json::jsonb #> '{methods,0,fields,1}'))))::text WHERE f_id = 8;
                UPDATE tb_social_platform SET f_connection_config_json = jsonb_set(f_connection_config_json::jsonb,
                    '{methods,0,fields,0,label}', '"自定义账号参数"')::text WHERE f_id = 9;
                CREATE TEMP TABLE original AS SELECT * FROM tb_social_platform;
                """;
        var verify = """
                DO $$ BEGIN
                    ASSERT (SELECT f_version = 18 AND f_connection_config_version = 6
                        AND f_connection_config_json::jsonb #> '{methods,0,fields}' = '[]'::jsonb
                        AND f_connection_config_json::jsonb #>> '{methods,0,guide,steps,0}' = '保留指引'
                        FROM tb_social_platform WHERE f_id = 1), 'known OAuth seed must be corrected';
                    ASSERT (SELECT f_version = 18 AND f_connection_config_version = 6
                        AND f_connection_config_json::jsonb #> '{methods,0,fields}' = '[]'::jsonb
                        AND f_connection_config_json::jsonb #> '{methods,1,fields}' = '[]'::jsonb
                        AND jsonb_array_length(f_connection_config_json::jsonb #> '{methods,2,fields}') = 1
                        FROM tb_social_platform WHERE f_id = 8), 'mixed custom method must survive';
                    ASSERT NOT EXISTS (SELECT * FROM tb_social_platform WHERE f_id NOT IN (1,8)
                        EXCEPT SELECT * FROM original WHERE f_id NOT IN (1,8)), 'custom definitions must not change';
                END $$;
                CREATE TEMP TABLE after_first AS SELECT * FROM tb_social_platform;
                """;
        assertThat(execute(setup + cleanup + verify + cleanup + """
                DO $$ BEGIN
                    ASSERT NOT EXISTS (SELECT * FROM tb_social_platform EXCEPT SELECT * FROM after_first), 'cleanup must be idempotent';
                END $$;
                SELECT 'legacy parameter cleanup passed';
                ROLLBACK;
                """)).contains("legacy parameter cleanup passed");
    }

    @Test
    @Timeout(45)
    void actualMapperHooksAssignMemberIdsEnforceOptimisticLockAndPageStoredScenes() throws Exception {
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
            interceptor.addInnerInterceptor(new PaginationInnerInterceptor(com.baomidou.mybatisplus.annotation.DbType.POSTGRE_SQL));
            configuration.addInterceptor(interceptor);
            for (String name : new String[]{"TbPlatformApplicationMapper", "TbPlatformSceneMapper", "TbSocialPlatformMapper"}) {
                var path = Path.of("src/main/resources/mapper/" + name + ".xml");
                try (var stream = Files.newInputStream(path)) {
                    new XMLMapperBuilder(stream, configuration, path.toString(), configuration.getSqlFragments()).parse();
                }
            }
            var factory = new MybatisSqlSessionFactoryBuilder().build(configuration);
            try (var session = factory.openSession(false)) {
                try {
                    try (var statement = session.getConnection().createStatement()) {
                        statement.execute("SET LOCAL search_path = pg_temp");
                        for (String owner : new String[]{"account", "publish"}) {
                            statement.execute(Files.readString(Path.of("sql/" + owner + "/01_schema.sql"))
                                    .replace("CREATE TABLE IF NOT EXISTS", "CREATE TEMP TABLE IF NOT EXISTS")
                                    .replaceAll("(?m)^(BEGIN|COMMIT);\\s*$", ""));
                        }
                        statement.execute("""
                                INSERT INTO tb_social_platform (f_id, f_platform_key, f_name, f_version, f_publish_config_json)
                                VALUES (1, 'fixture', '测试平台', 17,
                                    '{"schemaVersion":1,"applications":[],"scenes":[],"extension":{"keep":true}}');
                                INSERT INTO tb_social_platform (f_id, f_platform_key, f_name, f_sort_order)
                                VALUES (2, 'first', '排序平台', -1)
                                """);
                    }
                    var applications = session.getMapper(TbPlatformApplicationMapper.class);
                    var scenes = session.getMapper(TbPlatformSceneMapper.class);
                    var application = new TbPlatformApplication();
                    application.setPlatformKey("fixture"); application.setApplicationKey("fixture-app");
                    application.setApplicationName("应用"); application.setAuthType("clientHandoff");
                    application.setScopesJson("[]"); application.setStatus("disabled");
                    assertThat(applications.insert(application)).isEqualTo(1);
                    assertThat(application.getId()).isPositive();
                    var persisted = applications.selectById(application.getId());
                    assertThat(persisted.getVersion()).isZero();
                    persisted.setApplicationName("更新应用");
                    assertThat(applications.updateById(persisted)).isEqualTo(1);
                    assertThat(persisted.getVersion()).isEqualTo(1L);
                    application.setVersion(0L);
                    application.setApplicationName("过期覆盖");
                    assertThat(applications.updateById(application)).isZero();
                    assertThat(applications.selectById(application.getId()).getApplicationName()).isEqualTo("更新应用");
                    assertThat(applications.selectCount(Wrappers.<TbPlatformApplication>lambdaQuery()
                            .eq(TbPlatformApplication::getPlatformKey, "fixture"))).isEqualTo(1L);
                    for (int index = 0; index < 5; index++) {
                        var scene = new TbPlatformScene();
                        scene.setPlatformKey("fixture"); scene.setSceneKey("fixture.scene" + index);
                        scene.setName("图片"); scene.setContentType(index == 0 ? "article" : "image");
                        scene.setDeliveryMode("export"); scene.setDeliveryAction("export");
                        scene.setNextVersionNo(1); scene.setDisabled(true); scene.setEmergencyDisabled(false);
                        assertThat(scenes.insert(scene)).isEqualTo(1);
                        assertThat(scene.getId()).isPositive();
                    }
                    var page = scenes.selectFilteredPage(new Page<>(2, 3), "fixture", "image");
                    assertThat(page.getTotal()).isEqualTo(4L);
                    assertThat(page.getRecords()).hasSize(1).allMatch(value -> "image".equals(value.getContentType()));
                    var first = scenes.selectList(Wrappers.<TbPlatformScene>lambdaQuery()
                            .eq(TbPlatformScene::getPlatformKey, "fixture").orderByAsc(TbPlatformScene::getSceneKey)).getFirst();
                    first.setName("场景更新");
                    assertThat(scenes.updateById(first)).isEqualTo(1);
                    assertThat(scenes.selectById(first.getId()).getVersion()).isEqualTo(1L);
                    try (var statement = session.getConnection().createStatement()) {
                        statement.execute("""
                                INSERT INTO tb_platform_evidence (f_id, f_scene_key, f_source_type, f_source_reference,
                                    f_observed_at, f_review_due_at, f_summary)
                                VALUES (901, 'fixture.scene0', 'officialDocument', 'https://fixture.invalid/doc',
                                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP - INTERVAL '1 day', '隔离资料记录')
                                """);
                    }
                    var platforms = session.getMapper(TbSocialPlatformMapper.class);
                    var catalog = platforms.selectCatalogPage(new Page<>(1, 20), null, null, null, null, null, null);
                    assertThat(catalog.getTotal()).isEqualTo(2L);
                    assertThat(catalog.getRecords()).extracting(value -> value.platformKey()).containsExactly("first", "fixture");
                    var fixture = catalog.getRecords().get(1);
                    assertThat(fixture.alertCount()).isEqualTo(6L);
                    assertThat(fixture.verificationStatus()).isEqualTo("unverified");
                    assertThat(fixture.lastOfficialEvidenceTime()).isNotNull();
                    assertThat(platforms.selectAlertSummary("fixture")).anySatisfy(alert -> {
                        assertThat(alert.type()).isEqualTo("sceneDisabled");
                        assertThat(alert.count()).isEqualTo(5L);
                    }).anySatisfy(alert -> {
                        assertThat(alert.type()).isEqualTo("evidenceExpired");
                        assertThat(alert.count()).isEqualTo(1L);
                    });
                    try (var statement = session.getConnection().createStatement();
                         var rows = statement.executeQuery("""
                                 SELECT f_version, f_publish_config_json::jsonb #>> '{extension,keep}'
                                 FROM tb_social_platform WHERE f_platform_key = 'fixture'
                                 """)) {
                        assertThat(rows.next()).isTrue();
                        assertThat(rows.getLong(1)).isEqualTo(17L);
                        assertThat(rows.getString(2)).isEqualTo("true");
                    }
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
    void memberWritesPreserveOtherConfigurationsIdsAndIndependentVersions() throws Exception {
        var configuration = new Configuration();
        for (String name : new String[]{"TbPlatformApplicationMapper", "TbPlatformSceneMapper"}) {
            var path = Path.of("src/main/resources/mapper/" + name + ".xml");
            try (var stream = Files.newInputStream(path)) {
                new XMLMapperBuilder(stream, configuration, path.toString(), configuration.getSqlFragments()).parse();
            }
        }
        var application = new TbPlatformApplication();
        application.setId(81L); application.setPlatformKey("fixture");
        application.setApplicationKey("fixture-app"); application.setApplicationName("应用");
        application.setAuthType("clientHandoff"); application.setScopesJson("[]");
        application.setStatus("disabled"); application.setDisabledReason("未接入");
        application.setVersion(0L);
        var scene = new TbPlatformScene();
        scene.setId(91L); scene.setPlatformKey("fixture"); scene.setSceneKey("fixture.image");
        scene.setName("图片"); scene.setContentType("image"); scene.setPresentationSubtype("imageGallery");
        scene.setDeliveryMode("export"); scene.setDeliveryAction("export"); scene.setNextVersionNo(1);
        scene.setDisabled(true); scene.setEmergencyDisabled(false); scene.setVersion(0L);
        var script = new StringBuilder("""
                BEGIN;
                SET LOCAL search_path = pg_temp;
                CREATE TEMP TABLE tb_social_platform (
                    f_id bigint PRIMARY KEY, f_platform_key text, f_deleted integer,
                    f_version bigint, f_publish_config_json text, f_update_time timestamp
                ) ON COMMIT DROP;
                INSERT INTO tb_social_platform VALUES (1, 'fixture', 0, 17,
                    '{"schemaVersion":1,"applications":[],"scenes":[],"extension":{"keep":true}}', CURRENT_TIMESTAMP);
                """);
        script.append(sql(configuration, "TbPlatformApplicationMapper", "insert", application)).append(";\n");
        script.append(sql(configuration, "TbPlatformSceneMapper", "insert", scene)).append(";\n");
        // 相同成员重复添加不覆盖原配置，也不能生成第二份成员。
        script.append(sql(configuration, "TbPlatformSceneMapper", "insert", scene)).append(";\n");
        scene.setName("更新图片"); scene.setVersion(1L);
        script.append(sql(configuration, "TbPlatformSceneMapper", "updateById",
                Map.of("et", scene, "MP_OPTLOCK_VERSION_ORIGINAL", 0L))).append(";\n");
        scene.setName("过期覆盖"); scene.setVersion(1L);
        script.append(sql(configuration, "TbPlatformSceneMapper", "updateById",
                Map.of("et", scene, "MP_OPTLOCK_VERSION_ORIGINAL", 0L))).append(";\n");
        var canary = parameters("sceneKey", "fixture.image", "expectedVersion", 1L, "expectedPointer", null,
                "ruleBundleId", 101L, "operatorId", 5L);
        script.append(sql(configuration, "TbPlatformSceneMapper", "setCanaryPointer", canary)).append(";\n");
        // 错误原指针必须阻止覆盖；灰度操作不推进非灰度配置版本。
        script.append(sql(configuration, "TbPlatformSceneMapper", "setCanaryPointer", canary)).append(";\n");
        var activation = parameters("sceneKey", "fixture.image", "expectedVersion", 1L,
                "expectedCurrentRuleBundleId", null, "expectedCanaryRuleBundleId", 101L,
                "ruleBundleId", 102L, "operatorId", 5L);
        script.append(sql(configuration, "TbPlatformSceneMapper", "switchCurrentRule", activation)).append(";\n");
        script.append("SELECT 'scene', id, name, version, currentRuleBundleId, "
                + "COALESCE(canaryRuleBundleId::text, 'null') FROM (")
                .append(sql(configuration, "TbPlatformSceneMapper", "selectById", 91L)).append(") value;\n");
        application.setApplicationName("更新应用"); application.setVersion(1L);
        script.append(sql(configuration, "TbPlatformApplicationMapper", "updateById",
                Map.of("et", application, "MP_OPTLOCK_VERSION_ORIGINAL", 0L))).append(";\n");
        script.append("SELECT 'application', id, applicationName, version FROM (")
                .append(sql(configuration, "TbPlatformApplicationMapper", "selectById", 81L)).append(") value;\n");
        script.append("""
                SELECT 'owner', f_version, jsonb_array_length(f_publish_config_json::jsonb -> 'scenes'),
                    jsonb_array_length(f_publish_config_json::jsonb -> 'applications'),
                    f_publish_config_json::jsonb #>> '{extension,keep}' FROM tb_social_platform;
                ROLLBACK;
                """);
        var output = execute(script.toString());
        assertThat(output).contains("scene\t91\t更新图片\t2\t102\tnull",
                "application\t81\t更新应用\t1", "owner\t17\t1\t1\ttrue");
    }

    private String sql(Configuration configuration, String mapper, String method, Object parameters) {
        BoundSql bound = configuration.getMappedStatement(
                "com.pip.studio.module.account.mapper." + mapper + "." + method).getBoundSql(parameters);
        var metadata = configuration.newMetaObject(bound.getParameterObject());
        var segments = bound.getSql().split("\\?", -1);
        var result = new StringBuilder(segments[0]);
        for (int index = 0; index < bound.getParameterMappings().size(); index++) {
            String property = bound.getParameterMappings().get(index).getProperty();
            Object value = bound.hasAdditionalParameter(property) ? bound.getAdditionalParameter(property)
                    : parameters instanceof Number ? parameters : metadata.getValue(property);
            result.append(literal(value)).append(segments[index + 1]);
        }
        return result.toString();
    }

    private Map<String, Object> parameters(Object... values) {
        var result = new LinkedHashMap<String, Object>();
        for (int index = 0; index < values.length; index += 2) result.put((String) values[index], values[index + 1]);
        return result;
    }

    private String literal(Object value) {
        if (value == null) return "NULL";
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        return "'" + value.toString().replace("'", "''") + "'";
    }

    private String execute(String sql) throws Exception {
        var process = new ProcessBuilder("docker", "exec", "-i",
                System.getProperty("account.storedConfig.postgres.container", "pip-studio-postgres"), "psql",
                "-U", "pip_studio", "-d", "pip_studio", "-X", "-v", "ON_ERROR_STOP=1", "-At", "-F", "\t")
                .redirectErrorStream(true).start();
        try {
            try (var input = process.getOutputStream()) { input.write(sql.getBytes(StandardCharsets.UTF_8)); }
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.exitValue()).as(output).isZero();
            return output;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
