package com.pip.studio.module.user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.model.form.UserRegisterForm;
import com.pip.studio.module.user.model.vo.UserLoginVO;
import com.pip.studio.module.user.model.vo.UserSessionVO;
import com.pip.studio.module.user.model.vo.UserShellAccountVO;
import com.pip.studio.module.user.model.vo.UserShellUserVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserServicePayloadTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void buildShellUserReturnsTypedMaskedSnapshot() {
        TbUser user = new TbUser();
        user.setId(7L);
        user.setName("operator");
        user.setRole("admin");

        UserShellUserVO response = service().buildShellUser(user);

        assertThat(response.getId()).isEqualTo(7L);
        assertThat(response.getName()).isEqualTo("operator");
        assertThat(response.getRole()).isEqualTo("admin");
    }

    @Test
    void toSessionConvertsShellSnapshotToLowerCamelVo() {
        ObjectNode user = object();
        user.put("id", 7L);
        user.put("name", "operator");

        UserShellAccountVO account = UserShellAccountVO.builder()
                .id(18L)
                .platformKey("wechat_mp")
                .platformLabel("微信公众号")
                .name("默认公众号")
                .wechatAppId("wx123")
                .stickerDefaultImageCount(4)
                .build();

        ObjectNode workspace = object();
        workspace.put("id", 3L);
        workspace.put("name", "默认工作空间");
        workspace.put("defaultTimezone", "Asia/Shanghai");

        ObjectNode payload = object();
        payload.put("ok", true);
        payload.put("authenticated", true);
        payload.set("user", user);
        payload.set("activePlatformAccount", OBJECT_MAPPER.valueToTree(account));
        payload.set("platformAccounts", OBJECT_MAPPER.valueToTree(List.of(account)));
        payload.put("activeWorkspaceId", 3L);
        payload.set("activeWorkspace", workspace);
        payload.set("workspaces", array(workspace));
        payload.put("memberRole", "owner");
        payload.set("permissions", OBJECT_MAPPER.valueToTree(List.of("workspace.manage", "content.write")));

        UserSessionVO response = service().toSession(payload);

        assertThat(response.getAuthenticated()).isTrue();
        assertThat(response.getActivePlatformAccount().getWechatAppId()).isEqualTo("wx123");
        assertThat(response.getActivePlatformAccount().getStickerDefaultImageCount()).isEqualTo(4);
        assertThat(response.getActivePlatformAccount().getPlatformKey()).isEqualTo("wechat_mp");
        assertThat(response.getPlatformAccounts()).hasSize(1);
        assertThat(response.getActiveWorkspaceId()).isEqualTo(3L);
        assertThat(response.getActiveWorkspace().getDefaultTimezone()).isEqualTo("Asia/Shanghai");
        assertThat(response.getWorkspaces()).hasSize(1);
        assertThat(response.getMemberRole()).isEqualTo("owner");
        assertThat(response.getPermissions()).containsExactly("workspace.manage", "content.write");
    }

    @Test
    void toLoginConvertsRedirectAndNestedSession() {
        ObjectNode session = object();
        session.put("ok", true);
        session.put("authenticated", false);
        session.set("platformAccounts", array());
        session.set("workspaces", array());
        ObjectNode payload = object();
        payload.put("ok", true);
        payload.put("tokenName", "pip_studio_token");
        payload.put("tokenValue", "token-123");
        payload.set("session", session);

        UserLoginVO response = service().toLogin(payload);

        assertThat(response.getOk()).isTrue();
        assertThat(response.getTokenName()).isEqualTo("pip_studio_token");
        assertThat(response.getTokenValue()).isEqualTo("token-123");
        assertThat(response.getSession().getAuthenticated()).isFalse();
    }

    @Test
    void toShellAccountParsesPlatformAccountSnapshot() {
        PlatformAccountShellDTO account = PlatformAccountShellDTO.builder()
                .id(108L)
                .platformKey("wechat_mp")
                .platformLabel("微信公众号")
                .name("默认公众号")
                .authStatus("configured")
                .topics(List.of("AI", "增长"))
                .writingPersona("industry-observer")
                .writingPersonaLabel("行业观察者")
                .defaultTheme("professional-clean")
                .defaultThemeLabel("专业清爽")
                .build();

        UserShellAccountVO response = service().toShellAccount(OBJECT_MAPPER.valueToTree(account));

        assertThat(response.getId()).isEqualTo(108L);
        assertThat(response.getPlatformKey()).isEqualTo("wechat_mp");
        assertThat(response.getAuthStatus()).isEqualTo("configured");
        assertThat(response.getTopics()).containsExactly("AI", "增长");
        assertThat(response.getWritingPersonaLabel()).isEqualTo("行业观察者");
        assertThat(response.getDefaultThemeLabel()).isEqualTo("专业清爽");
    }

    @Test
    void parseUserTextArrayReturnsEmptyForInvalidJson() {
        UserProfileNormalizer normalizer = new UserProfileNormalizer();

        assertThat(normalizer.parseTextArray("{\"unexpected\":true}")).isEmpty();
        assertThat(normalizer.parseTextArray("not-json")).isEmpty();
    }

    @Test
    void normalizerReturnsJacksonObjectSnapshot() {
        TbUser user = new TbUser();
        user.setId(7L);
        user.setName("operator");
        user.setRole("admin");

        ObjectNode normalized = new UserProfileNormalizer().normalizeUser(user);

        assertThat(normalized.get("name").asText()).isEqualTo("operator");
        assertThat(normalized.has("password_text")).isFalse();
        assertThat(normalized.has("llm_profiles")).isFalse();
        assertThat(normalized.has("image_profiles")).isFalse();
    }

    @Test
    void registerRejectsInvalidAccountOrWeakPassword() {
        UserRegisterForm spacedName = registerForm("creator name", "Password1!");
        UserRegisterForm weakPassword = registerForm("creator@example.com", "password");

        assertThatThrownBy(() -> service().register(spacedName))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getCodeInt()).isEqualTo(Code.REGISTER_PARAM_INVALID.getCode()));
        assertThatThrownBy(() -> service().register(weakPassword))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getCodeInt()).isEqualTo(Code.REGISTER_PARAM_INVALID.getCode()));
    }

    private UserService service() {
        return new UserService(
                null,
                new UserProfileNormalizer(),
                null,
                null,
                null,
                null
        );
    }

    private static UserRegisterForm registerForm(String name, String password) {
        UserRegisterForm form = new UserRegisterForm();
        form.setName(name);
        form.setPassword(password);
        return form;
    }

    private static ObjectNode object() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private static ArrayNode array(ObjectNode... items) {
        ArrayNode array = OBJECT_MAPPER.createArrayNode();
        for (ObjectNode item : items) {
            array.add(item);
        }
        return array;
    }
}
