package com.pip.studio.module.admin.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AdminPermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.mapper.TbAdminPermissionGrantMapper;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserReferenceService;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.pip.studio.common.enums.AdminPermissionEnum.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 用真实初始化 SQL、Mapper 和权限 Service 验证首次管理员职责。
 * 仅在当前连接创建 TEMP 表、固定 pg_temp 搜索路径并最终回滚，不读取或写入 public。
 */
@EnabledIfSystemProperty(named = "admin.permission.seed.postgres.enabled", matches = "true")
@Timeout(45)
class AdminPermissionSeedPostgresTest {
    /** 受控初始化的固定内置管理员，其他 admin 角色不自动获得这些职责。 */
    private static final long ADMIN_ID = 1101000000000001L;
    /** 页面维护所需的五项职责及独立权限维护职责，不包含发布规则的高级治理职责。 */
    private static final List<AdminPermissionEnum> INITIAL_PERMISSIONS = List.of(
            PERMISSION_MANAGE, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT,
            SOCIAL_PLATFORM_INTEGRATION_EDIT, SOCIAL_PLATFORM_ACCOUNT_READ, SOCIAL_PLATFORM_ACCOUNT_EDIT);
    /** 会话中的角色不作为授权依据，Service 仍重新读取数据库身份和显式职责。 */
    private static final CurrentUserIdentity ADMIN = new CurrentUserIdentity(ADMIN_ID, "admin", "admin");

    @Test
    void freshInitializationGrantsOnlySpecifiedAdminAndStillEnforcesIndependentDuties() throws Exception {
        try (var fixture = new Fixture()) {
            fixture.seedUsers();
            fixture.execute("""
                    INSERT INTO tb_user (f_id, f_name, f_role) VALUES
                        (701, 'other-admin', 'admin'), (702, 'ordinary-user', 'user')
                    """);
            fixture.seedSystem();

            assertThat(fixture.permissions.current(ADMIN).permissions())
                    .containsExactlyInAnyOrderElementsOf(INITIAL_PERMISSIONS);
            assertThatCode(() -> fixture.permissions.require(ADMIN,
                    INITIAL_PERMISSIONS.toArray(AdminPermissionEnum[]::new))).doesNotThrowAnyException();
            for (var permission : AdminPermissionEnum.values()) {
                if (!INITIAL_PERMISSIONS.contains(permission)) {
                    assertDenied(fixture, ADMIN, permission);
                }
            }
            for (var actor : List.of(new CurrentUserIdentity(701L, "other-admin", "admin"),
                    new CurrentUserIdentity(702L, "ordinary-user", "admin"))) {
                assertThat(fixture.permissions.current(actor).permissions()).isEmpty();
                assertDenied(fixture, actor, SOCIAL_PLATFORM_READ);
                assertDenied(fixture, actor, SOCIAL_PLATFORM_ACCOUNT_READ);
                assertDenied(fixture, actor, PERMISSION_MANAGE);
            }
            assertThat(fixture.rows()).hasSize(INITIAL_PERMISSIONS.size());
            try (var statement = fixture.session.getConnection().createStatement();
                 var result = statement.executeQuery("""
                         SELECT count(*) FROM tb_admin_permission_grant
                         WHERE f_subject_user_id = 1101000000000001
                           AND f_create_user_id = 1101000000000901
                           AND f_update_user_id = 1101000000000901
                           AND f_enabled = true AND f_deleted = 0 AND f_version = 0
                           AND f_reason LIKE '系统首次初始化：%'
                         """)) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt(1)).isEqualTo(INITIAL_PERMISSIONS.size());
            }

            fixture.execute("UPDATE tb_user SET f_status = 'disabled' WHERE f_id = " + ADMIN_ID);
            assertDenied(fixture, ADMIN, SOCIAL_PLATFORM_READ);
        }
    }

    @Test
    void repeatedInitializationPreservesRevocationsDeletionReasonsVersionsAndMissingDuties() throws Exception {
        try (var fixture = new Fixture()) {
            fixture.seedUsers();
            fixture.seedSystem();
            fixture.execute("""
                    UPDATE tb_admin_permission_grant
                    SET f_enabled = false, f_reason = '用户已撤销', f_version = 8,
                        f_update_user_id = 701, f_update_time = TIMESTAMP '2026-10-01 12:00:00'
                    WHERE f_permission_key = 'socialPlatform.read';
                    UPDATE tb_admin_permission_grant
                    SET f_deleted = 1, f_reason = '保留已删除授权', f_version = 13,
                        f_update_user_id = 702, f_refresh_time = 91
                    WHERE f_permission_key = 'socialPlatform.account.read'
                    """);
            var before = fixture.rows();
            fixture.seedSystem();
            assertThat(fixture.rows()).isEqualTo(before);
            assertDenied(fixture, ADMIN, SOCIAL_PLATFORM_READ);
            assertDenied(fixture, ADMIN, SOCIAL_PLATFORM_ACCOUNT_READ);

            // 即使某一项已被物理移除，存在其余历史授予时也不能重新补权。
            fixture.execute("""
                    DELETE FROM tb_admin_permission_grant
                    WHERE f_permission_key = 'socialPlatform.config.edit'
                    """);
            before = fixture.rows();
            fixture.seedSystem();
            assertThat(fixture.rows()).isEqualTo(before).hasSize(INITIAL_PERMISSIONS.size() - 1);
            assertDenied(fixture, ADMIN, SOCIAL_PLATFORM_CONFIG_EDIT);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DELETE FROM tb_user WHERE f_id = 1101000000000001",
            "UPDATE tb_user SET f_name = 'different-admin' WHERE f_id = 1101000000000001",
            "UPDATE tb_user SET f_role = 'user' WHERE f_id = 1101000000000001",
            "UPDATE tb_user SET f_status = 'disabled' WHERE f_id = 1101000000000001",
            "UPDATE tb_user SET f_deleted = 1 WHERE f_id = 1101000000000001"
    })
    void bootstrapDoesNotGrantInvalidOrReplacedTarget(String mutation) throws Exception {
        try (var fixture = new Fixture()) {
            fixture.seedUsers();
            fixture.execute(mutation);
            fixture.seedSystem();
            assertThat(fixture.rows()).isEmpty();
            assertDenied(fixture, ADMIN, SOCIAL_PLATFORM_READ);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DELETE FROM tb_user WHERE f_id = 1101000000000901",
            "UPDATE tb_user SET f_role = 'user' WHERE f_id = 1101000000000901",
            "UPDATE tb_user SET f_status = 'active' WHERE f_id = 1101000000000901",
            "UPDATE tb_user SET f_deleted = 1 WHERE f_id = 1101000000000901"
    })
    void bootstrapRequiresExistingSystemPrincipal(String mutation) throws Exception {
        try (var fixture = new Fixture()) {
            fixture.seedUsers();
            fixture.execute(mutation);
            fixture.seedSystem();
            assertThat(fixture.rows()).isEmpty();
            assertDenied(fixture, ADMIN, PERMISSION_MANAGE);
        }
    }

    @Test
    void anyHistoricalGrantIncludingIdCollisionBlocksWholeBootstrap() throws Exception {
        try (var fixture = new Fixture()) {
            fixture.seedUsers();
            fixture.execute("""
                    INSERT INTO tb_admin_permission_grant
                        (f_id, f_subject_user_id, f_permission_key, f_enabled, f_reason,
                         f_create_user_id, f_update_user_id, f_version, f_deleted)
                    VALUES (1101000000010201, 701, 'unknown.historical', false,
                        '其他用户的已删除历史授权', 1101000000000901, 1101000000000901, 23, 1)
                    """);
            var before = fixture.rows();
            fixture.seedSystem();
            assertThat(fixture.rows()).isEqualTo(before).hasSize(1);
            assertThat(fixture.permissions.current(ADMIN).permissions()).isEmpty();
            assertDenied(fixture, ADMIN, SOCIAL_PLATFORM_READ);
        }
    }

    private static void assertDenied(Fixture fixture, CurrentUserIdentity actor, AdminPermissionEnum permission) {
        assertThatThrownBy(() -> fixture.permissions.require(actor, permission))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.ADMIN_PERMISSION_DENIED.getCode());
    }

    private static final class Fixture implements AutoCloseable {
        private final PooledDataSource dataSource = new PooledDataSource("org.postgresql.Driver",
                System.getProperty("admin.permission.seed.db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                System.getProperty("admin.permission.seed.db.user", "pip_studio"),
                System.getProperty("admin.permission.seed.db.password", "pip_studio_dev"));
        private final SqlSession session;
        private final AdminPermissionService permissions;

        private Fixture() throws Exception {
            var configuration = new MybatisConfiguration(new Environment(
                    "admin-permission-seed", new JdbcTransactionFactory(), dataSource));
            for (String name : new String[]{"TbAdminPermissionGrantMapper", "TbUserMapper"}) {
                var path = Path.of("src/main/resources/mapper/" + name + ".xml");
                try (var stream = Files.newInputStream(path)) {
                    new XMLMapperBuilder(stream, configuration, path.toString(), configuration.getSqlFragments()).parse();
                }
            }
            session = new MybatisSqlSessionFactoryBuilder().build(configuration).openSession(false);
            try {
                execute("SET LOCAL search_path = pg_temp");
                for (String owner : new String[]{"user", "system"}) {
                    // system Schema 的 COMMIT 之后是 public 只读诊断，不属于本隔离测试。
                    String schema = Files.readString(Path.of("sql/" + owner + "/01_schema.sql"))
                            .split("COMMIT;", 2)[0].replace("CREATE TABLE IF NOT EXISTS", "CREATE TEMP TABLE IF NOT EXISTS");
                    execute(withoutTransactionBoundaries(schema));
                }
                permissions = new AdminPermissionService(session.getMapper(TbAdminPermissionGrantMapper.class),
                        new UserReferenceService(session.getMapper(TbUserMapper.class)));
            } catch (Exception error) {
                session.rollback(true);
                session.close();
                dataSource.forceCloseAll();
                throw error;
            }
        }

        private void seedUsers() throws Exception {
            execute(withoutTransactionBoundaries(Files.readString(Path.of("sql/user/02_init_data.sql"))));
        }

        private void seedSystem() throws Exception {
            execute(withoutTransactionBoundaries(Files.readString(Path.of("sql/system/02_init_data.sql"))));
        }

        private void execute(String sql) throws Exception {
            try (var statement = session.getConnection().createStatement()) {
                statement.execute(sql);
            }
        }

        private Map<Long, String> rows() throws Exception {
            var result = new LinkedHashMap<Long, String>();
            try (var statement = session.getConnection().createStatement();
                 var rows = statement.executeQuery("""
                         SELECT f_id, row_to_json(record)::text
                         FROM tb_admin_permission_grant record ORDER BY f_id
                         """)) {
                while (rows.next()) result.put(rows.getLong(1), rows.getString(2));
            }
            return result;
        }

        private static String withoutTransactionBoundaries(String sql) {
            return sql.replaceAll("(?m)^(BEGIN|COMMIT);\\R?", "");
        }

        @Override
        public void close() {
            try {
                session.rollback(true);
            } finally {
                session.close();
                dataSource.forceCloseAll();
            }
        }
    }
}
