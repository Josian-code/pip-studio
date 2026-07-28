package com.pip.studio.module.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.PasswordCryptoUtils;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.model.form.LoginForm;
import com.pip.studio.module.user.model.form.UserRegisterForm;
import com.pip.studio.module.user.model.vo.UserLoginVO;
import com.pip.studio.module.user.model.vo.UserLogoutVO;
import com.pip.studio.module.user.model.vo.UserSessionVO;
import com.pip.studio.module.user.model.vo.UserShellAccountVO;
import com.pip.studio.module.user.model.vo.UserShellUserVO;
import com.pip.studio.module.user.model.vo.UserShellWorkspaceVO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 用户服务，负责登录会话和账号快照组装。
 */
@Service
@RequiredArgsConstructor
public class UserService {

    /**
     * 普通用户角色标识。
     */
    private static final String USER_ROLE = "user";
    /**
     * 非安全短标识字符匹配规则。
     */
    private static final Pattern NON_SLUG_CHARS = Pattern.compile("[^\\w\\u4e00-\\u9fff-]+");
    /**
     * 连续短横线匹配规则。
     */
    private static final Pattern DUPLICATE_DASH = Pattern.compile("-{2,}");
    /**
     * 本地账号注册名规则：允许邮箱和常见用户名字符，但不允许空白字符。
     */
    private static final Pattern ACCOUNT_NAME_PATTERN = Pattern.compile("\\S{3,64}");
    /**
     * 用户模块内部 JSON tree 工具。
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final TbUserMapper userMapper;
    private final UserProfileNormalizer profileNormalizer;
    private final CurrentUserContext currentUserContext;
    private final AuthSessionService authSessionService;
    private final WorkspaceService workspaceApplicationService;
    private final PlatformAccountService platformAccountService;

    /**
     * 查询当前会话状态，未登录时返回匿名会话结构。
     *
     * @param session 当前 HTTP 会话
     * @return typed 会话响应
     */
    public UserSessionVO session(HttpSession session) {
        return toSession(sessionPayload(session));
    }

    /**
     * 查询当前会话状态，未登录时返回匿名会话结构。
     *
     * @param session 当前 HTTP 会话
     * @return 会话响应数据
     */
    private ObjectNode sessionPayload(HttpSession session) {
        TbUser user = currentUser(session);
        if (user == null) {
            return anonymousSessionPayload();
        }
        return buildSessionPayload(user.getId());
    }

    /**
     * 使用账号和密码登录，成功后写入服务端会话。
     *
     * @param form    登录请求
     * @param session 当前 HTTP 会话
     * @return 登录结果
     */
    @Transactional(rollbackFor = Exception.class)
    public UserLoginVO login(LoginForm form, HttpSession session) {
        String name = profileNormalizer.text(form == null ? "" : form.getName());
        String passwordDigest = PasswordCryptoUtils.normalizePasswordDigest(form == null ? "" : form.getPassword());
        if (name.isBlank() || passwordDigest.isBlank()) {
            throw new BusinessException(Code.LOGIN_PARAM_INVALID);
        }

        TbUser existing = getUserByName(name);
        if (existing == null) {
            throw new BusinessException(Code.LOGIN_FAILED);
        }
        if (!PasswordCryptoUtils.matchesPasswordDigest(existing.getPasswordText(), passwordDigest)) {
            throw new BusinessException(Code.LOGIN_FAILED);
        }
        upgradeStoredPasswordDigestIfNeeded(existing, passwordDigest);

        workspaceApplicationService.ensureDefaultWorkspaceId(existing.getId(), existing.getName());
        authSessionService.login(existing.getId());
        clearSessionUserId(session);
        return toLogin(loginPayload(existing.getId()));
    }

    /**
     * 注册本地账号并初始化默认工作空间，不写入服务端登录态。
     *
     * @param form 注册请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void register(UserRegisterForm form) {
        String name = profileNormalizer.text(form == null ? "" : form.getName());
        String password = profileNormalizer.text(form == null ? "" : form.getPassword());
        if (name.isBlank() || password.isBlank()) {
            throw new BusinessException(Code.LOGIN_PARAM_INVALID);
        }
        String passwordDigest = PasswordCryptoUtils.normalizePasswordDigest(password);
        if (!ACCOUNT_NAME_PATTERN.matcher(name).matches() || passwordDigest.isBlank()) {
            throw new BusinessException(Code.REGISTER_PARAM_INVALID);
        }
        if (getUserByName(name) != null) {
            throw new BusinessException(Code.USERNAME_EXISTS);
        }

        TbUser created = createPasswordUser(name, passwordDigest);
        workspaceApplicationService.ensureDefaultWorkspaceId(created.getId(), created.getName());
    }

    /**
     * 清空当前登录会话。
     *
     * @param session 当前 HTTP 会话
     * @return typed 退出登录响应
     */
    public UserLogoutVO logoutTyped(HttpSession session) {
        return toLogout(logoutPayload(session));
    }

    /**
     * 清空当前登录会话。
     *
     * @param session 当前 HTTP 会话
     * @return 退出登录响应数据
     */
    private ObjectNode logoutPayload(HttpSession session) {
        authSessionService.logout();
        if (session != null) {
            session.invalidate();
        }
        ObjectNode result = objectNode();
        result.put("ok", true);
        return result;
    }

    /**
     * 构造未登录会话响应。
     *
     * @return 匿名会话响应
     */
    private ObjectNode anonymousSessionPayload() {
        ObjectNode result = objectNode();
        result.put("authenticated", false);
        result.set("user", NullNode.getInstance());
        result.set("activePlatformAccount", NullNode.getInstance());
        result.set("platformAccounts", arrayNode());
        result.set("activeWorkspace", NullNode.getInstance());
        result.set("workspaces", arrayNode());
        result.put("memberRole", "");
        result.set("permissions", arrayNode());
        return result;
    }

    /**
     * 构造登录成功响应。
     *
     * @param userId 用户 ID
     * @return 登录成功响应
     */
    private ObjectNode loginPayload(Long userId) {
        ObjectNode sessionPayload = buildSessionPayload(userId);
        ObjectNode result = objectNode();
        result.put("ok", true);
        result.put("tokenName", profileNormalizer.text(authSessionService.currentTokenName()));
        result.put("tokenValue", profileNormalizer.text(authSessionService.currentTokenValue()));
        result.set("session", sessionPayload);
        return result;
    }

    /**
     * 构造应用 shell 会话快照。
     *
     * @param userId 用户 ID
     * @return typed 会话快照
     */
    public UserSessionVO buildSession(Long userId) {
        return toSession(buildSessionPayload(userId));
    }

    /**
     * 构造应用 shell 会话快照。
     *
     * @param userId 用户 ID
     * @return 会话快照
     */
    private ObjectNode buildSessionPayload(Long userId) {
        TbUser user = userMapper.selectById(userId);
        ObjectNode normalizedUser = profileNormalizer.normalizeUser(user);
        WorkspaceShellDTO activeWorkspace = workspaceApplicationService.ensureDefaultWorkspaceShell(userId, user == null ? "" : user.getName());
        String memberRole = workspaceApplicationService.activeMemberRole(activeWorkspace.id(), userId, WorkspaceService.ROLE_OWNER);
        PlatformAccountShellDTO activePlatformAccount = platformAccountService.activeShell(userId);
        List<PlatformAccountShellDTO> platformAccounts = platformAccountService.shellList(userId);
        ArrayNode workspaces = arrayNode();
        for (WorkspaceShellDTO workspace : workspaceApplicationService.listActiveWorkspaceShells(userId)) {
            workspaces.add(serializeWorkspaceShell(workspace));
        }
        ObjectNode result = objectNode();
        result.put("ok", true);
        result.put("authenticated", true);
        result.set("user", profileNormalizer.serializeUserShell(normalizedUser));
        result.set("activePlatformAccount", toJsonNode(activePlatformAccount));
        result.set("platformAccounts", toJsonNode(platformAccounts));
        result.put("activeWorkspaceId", activeWorkspace.id());
        result.set("activeWorkspace", serializeWorkspaceShell(activeWorkspace));
        result.set("workspaces", workspaces);
        result.put("memberRole", memberRole);
        result.set("permissions", toJsonNode(permissionsForRole(memberRole)));
        return result;
    }

    /**
     * 转换会话响应。
     *
     * @param payload 内部会话快照
     * @return typed 会话响应
     */
    UserSessionVO toSession(Object payload) {
        if (payload instanceof UserSessionVO session) {
            return session;
        }
        if (payload instanceof JsonNode node) {
            return toSessionPayload(node);
        }
        if (payload == null) {
            return toSessionPayload(null);
        }
        try {
            return toSessionPayload(toJsonNode(payload));
        } catch (Exception ignored) {
            return toSessionPayload(null);
        }
    }

    /**
     * 转换会话 JSON 响应。
     *
     * @param payload 内部会话快照
     * @return typed 会话响应
     */
    private UserSessionVO toSessionPayload(JsonNode payload) {
        JsonNode source = payload == null ? NullNode.getInstance() : payload;
        return UserSessionVO.builder()
                .ok(voBoolValue(source.get("ok")))
                .authenticated(Boolean.TRUE.equals(voBoolValue(source.get("authenticated"))))
                .user(toShellUser(source.get("user")))
                .activePlatformAccount(toShellAccount(voFirstValue(source, "activePlatformAccount", "active_platform_account")))
                .platformAccounts(toShellAccounts(voFirstValue(source, "platformAccounts", "platform_accounts")))
                .activeWorkspaceId(voLongValue(voFirstValue(source, "activeWorkspaceId", "active_workspace_id")))
                .activeWorkspace(toShellWorkspace(source.get("activeWorkspace")))
                .workspaces(toShellWorkspaces(source.get("workspaces")))
                .memberRole(voFirstText(source, "memberRole", "member_role"))
                .permissions(voStrings(voFirstArray(source, "permissions")))
                .build();
    }

    /**
     * 转换登录响应。
     *
     * @param payload 内部登录响应
     * @return typed 登录响应
     */
    UserLoginVO toLogin(JsonNode payload) {
        JsonNode source = payload == null ? NullNode.getInstance() : payload;
        return UserLoginVO.builder()
                .ok(Boolean.TRUE.equals(voBoolValue(source.get("ok"))))
                .tokenName(voFirstText(source, "tokenName", "token_name"))
                .tokenValue(voFirstText(source, "tokenValue", "token_value"))
                .session(toSession(source.get("session")))
                .build();
    }

    /**
     * 转换退出登录响应。
     *
     * @param payload 内部退出响应
     * @return typed 退出响应
     */
    UserLogoutVO toLogout(JsonNode payload) {
        JsonNode source = payload == null ? NullNode.getInstance() : payload;
        return UserLogoutVO.builder()
                .ok(Boolean.TRUE.equals(voBoolValue(source.get("ok"))))
                .build();
    }

    /**
     * 构造应用 Shell 用户 typed 快照。
     *
     * @param user 用户实体
     * @return typed 用户快照
     */
    public UserShellUserVO buildShellUser(TbUser user) {
        return toShellUser(profileNormalizer.serializeUserShell(profileNormalizer.normalizeUser(user)));
    }

    /**
     * 构造应用 Shell 用户 typed 快照。
     *
     * @param userId 用户 ID
     * @return typed 用户快照
     */
    public UserShellUserVO buildShellUser(Long userId) {
        if (userId == null) {
            return null;
        }
        TbUser user = userMapper.selectById(userId);
        if (user == null) {
            return null;
        }
        return buildShellUser(user);
    }

    /**
     * 查询跨模块使用的用户引用快照。
     *
     * @param userId 用户 ID
     * @return 用户引用快照，用户不存在时返回 null
     */
    public UserRefDTO userRef(Long userId) {
        if (userId == null) {
            return null;
        }
        TbUser user = userMapper.selectById(userId);
        if (user == null) {
            return null;
        }
        return toUserRef(user);
    }

    /**
     * 查询必须存在的跨模块用户引用快照。
     *
     * @param userId 用户 ID
     * @return 用户引用快照
     */
    public UserRefDTO requireUserRef(Long userId) {
        UserRefDTO user = userRef(userId);
        if (user == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        return user;
    }

    /**
     * 将用户实体转换为跨模块用户引用快照。
     *
     * @param user 用户实体
     * @return 用户引用快照，用户不存在时返回 null
     */
    public UserRefDTO toUserRef(TbUser user) {
        if (user == null || user.getId() == null) {
            return null;
        }
        return new UserRefDTO(
                user.getId(),
                profileNormalizer.text(user.getName()),
                profileNormalizer.text(user.getRole())
        );
    }

    /**
     * 转换应用 Shell 用户快照。
     *
     * @param source 内部用户快照
     * @return typed 用户快照
     */
    UserShellUserVO toShellUser(JsonNode source) {
        if (source == null || !source.isObject()) {
            return null;
        }
        return UserShellUserVO.builder()
                .id(voLongValue(source.get("id")))
                .name(voText(source.get("name")))
                .username(voFirstText(source, "username", "name"))
                .nickname(voText(source.get("nickname")))
                .role(voText(source.get("role")))
                .status(voText(source.get("status")))
                .avatarUrl(voFirstText(source, "avatarUrl", "avatar_url"))
                .phone(voText(source.get("phone")))
                .email(voText(source.get("email")))
                .intro(voText(source.get("intro")))
                .subscriptionName(voFirstText(source, "subscriptionName", "subscription_name"))
                .subscriptionExpiresAt(voFirstText(source, "subscriptionExpiresAt", "subscription_expires_at"))
                .wechatOpenId(voFirstText(source, "wechatOpenId", "wechat_open_id", "wxOpenid", "wx_openid"))
                .wechatName(voFirstText(source, "wechatName", "wechat_name"))
                .qqOpenId(voFirstText(source, "qqOpenId", "qq_open_id"))
                .qqName(voFirstText(source, "qqName", "qq_name"))
                .build();
    }

    /**
     * 转换应用 Shell 账号快照。
     *
     * @param source 内部账号快照
     * @return typed 账号快照
     */
    UserShellAccountVO toShellAccount(Object value) {
        if (value instanceof UserShellAccountVO account) {
            return account;
        }
        JsonNode source = value instanceof JsonNode node ? node : null;
        if (source == null || !source.isObject()) {
            return null;
        }
        return UserShellAccountVO.builder()
                .id(voLongValue(source.get("id")))
                .platformKey(voFirstText(source, "platformKey", "platform_key"))
                .platformLabel(voFirstText(source, "platformLabel", "platform_label"))
                .name(voText(source.get("name")))
                .externalAccountId(voFirstText(source, "externalAccountId", "external_account_id"))
                .authStatus(voFirstText(source, "authStatus", "auth_status"))
                .active(voBoolValue(source.get("active")))
                .topics(voStrings(voFirstArray(source, "topics")))
                .styleProfile(voFirstText(source, "styleProfile", "style_profile"))
                .writingPersona(voFirstText(source, "writingPersona", "writing_persona"))
                .writingPersonaLabel(voFirstText(source, "writingPersonaLabel", "writing_persona_label"))
                .defaultTheme(voFirstText(source, "defaultTheme", "default_theme"))
                .defaultThemeLabel(voFirstText(source, "defaultThemeLabel", "default_theme_label"))
                .audience(voText(source.get("audience")))
                .tone(voText(source.get("tone")))
                .notes(voText(source.get("notes")))
                .stickerDefaultImageCount(voIntValue(voFirstValue(source, "stickerDefaultImageCount", "sticker_default_image_count"), 3))
                .stickerDefaultRatio(voFirstText(source, "stickerDefaultRatio", "sticker_default_ratio"))
                .stickerDefaultCaptionWords(voIntValue(voFirstValue(source, "stickerDefaultCaptionWords", "sticker_default_caption_words"), 120))
                .stickerNotes(voFirstText(source, "stickerNotes", "sticker_notes"))
                .wechatAuthor(voFirstText(source, "wechatAuthor", "wechat_author"))
                .wechatAppId(voFirstText(source, "wechatAppId", "wechat_appid"))
                .wechatSecret(voFirstText(source, "wechatSecret", "wechat_secret"))
                .build();
    }

    private UserShellWorkspaceVO toShellWorkspace(JsonNode source) {
        if (source == null || !source.isObject()) {
            return null;
        }
        return UserShellWorkspaceVO.builder()
                .id(voLongValue(source.get("id")))
                .name(voText(source.get("name")))
                .status(voText(source.get("status")))
                .defaultTimezone(voText(source.get("defaultTimezone")))
                .build();
    }

    private List<UserShellAccountVO> toShellAccounts(Object value) {
        List<UserShellAccountVO> result = new ArrayList<>();
        if (value instanceof JsonNode node) {
            if (node.isArray()) {
                for (JsonNode itemNode : node) {
                    UserShellAccountVO account = toShellAccount(itemNode);
                    if (account != null) {
                        result.add(account);
                    }
                }
            }
            return result;
        }
        if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                UserShellAccountVO account = toShellAccount(item);
                if (account != null) {
                    result.add(account);
                }
            }
            return result;
        }
        return result;
    }

    private List<UserShellWorkspaceVO> toShellWorkspaces(JsonNode items) {
        List<UserShellWorkspaceVO> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode node : items) {
            UserShellWorkspaceVO item = toShellWorkspace(node);
            if (item != null) {
                result.add(item);
            }
        }
        return result;
    }

    private List<String> voStrings(JsonNode items) {
        List<String> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            String text = voText(item);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private JsonNode voFirstObject(JsonNode source, String... keys) {
        if (source == null || !source.isObject()) {
            return objectNode();
        }
        for (String key : keys) {
            JsonNode value = source.get(key);
            if (value != null && value.isObject()) {
                return value;
            }
        }
        return objectNode();
    }

    private JsonNode voFirstArray(JsonNode source, String... keys) {
        if (source == null || !source.isObject()) {
            return arrayNode();
        }
        for (String key : keys) {
            JsonNode value = source.get(key);
            if (value != null && value.isArray()) {
                return value;
            }
        }
        return arrayNode();
    }

    private JsonNode voFirstValue(JsonNode source, String... keys) {
        if (source == null || !source.isObject()) {
            return null;
        }
        for (String key : keys) {
            JsonNode value = source.get(key);
            if (value != null && !value.isNull()) {
                return value;
            }
        }
        return null;
    }

    private String voFirstText(JsonNode source, String... keys) {
        Object value = voFirstValue(source, keys);
        return voText(value);
    }

    private String voText(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return "";
            }
            return (node.isValueNode() ? node.asText() : node.toString()).trim();
        }
        return value == null ? "" : String.valueOf(value).trim();
    }

    private Boolean voBoolValue(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isBoolean()) {
                return node.asBoolean();
            }
            if (node.isNull() || node.isMissingNode()) {
                return null;
            }
            String text = voText(node);
            return text.isBlank() ? null : Boolean.parseBoolean(text);
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        String text = voText(value);
        return text.isBlank() ? null : Boolean.parseBoolean(text);
    }

    private Long voLongValue(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNumber()) {
                return node.longValue();
            }
            if (node.isNull() || node.isMissingNode()) {
                return null;
            }
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        String text = voText(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Integer voIntValue(Object value, int fallback) {
        if (value instanceof JsonNode node) {
            if (node.isNumber()) {
                return node.intValue();
            }
            if (node.isNull() || node.isMissingNode()) {
                return fallback;
            }
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        String text = voText(value);
        if (text.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private JsonNode toJsonNode(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        if (value instanceof JsonNode node) {
            return node;
        }
        try {
            return OBJECT_MAPPER.valueToTree(value);
        } catch (Exception ignored) {
            return NullNode.getInstance();
        }
    }

    private ObjectNode objectValue(JsonNode value) {
        return value instanceof ObjectNode object ? object : objectNode();
    }

    private ArrayNode arrayValue(JsonNode value) {
        return value instanceof ArrayNode array ? array : arrayNode();
    }

    /**
     * 查询当前会话用户身份快照。
     *
     * @param session 当前 HTTP 会话
     * @return 当前用户身份
     */
    public CurrentUserIdentity currentUserIdentity(HttpSession session) {
        TbUser user = requireCurrentUser(session);
        return new CurrentUserIdentity(
                user.getId(),
                profileNormalizer.text(user.getName()),
                profileNormalizer.text(user.getRole())
        );
    }

    /**
     * 查询当前会话用户。
     *
     * @param session 当前 HTTP 会话
     * @return 用户实体，未登录或用户不存在时返回 null
     */
    public TbUser currentUser(HttpSession session) {
        TbUser requestUser = currentUserContext.currentUser();
        if (requestUser != null) {
            return requestUser;
        }
        Long currentUserId = currentUserContext.currentUserId();
        if (currentUserId != null) {
            return userMapper.selectById(currentUserId);
        }
        if (session == null) {
            return null;
        }
        Object rawUserId = session.getAttribute(AuthSessionService.LEGACY_SESSION_USER_ID);
        Long userId = longValue(rawUserId);
        if (userId == null) {
            return null;
        }
        TbUser user = userMapper.selectById(userId);
        if (user == null) {
            clearSessionUserId(session);
            return null;
        }
        authSessionService.login(userId);
        clearSessionUserId(session);
        return user;
    }

    /**
     * 读取当前请求用户，受保护业务入口缺少用户上下文时走统一错误码。
     *
     * @param session 当前 HTTP 会话
     * @return 当前用户实体
     */
    private TbUser requireCurrentUser(HttpSession session) {
        TbUser user = currentUser(session);
        if (user == null) {
            throw new BusinessException(Code.NOT_LOGIN);
        }
        return user;
    }

    private void clearSessionUserId(HttpSession session) {
        if (session != null) {
            session.removeAttribute(AuthSessionService.LEGACY_SESSION_USER_ID);
        }
    }

    /**
     * 按用户名大小写不敏感查询用户。
     *
     * @param name 用户名
     * @return 用户实体
     */
    private TbUser getUserByName(String name) {
        return userMapper.selectOne(new LambdaQueryWrapper<TbUser>()
                .apply("lower(f_name) = lower({0})", profileNormalizer.text(name))
                .orderByAsc(TbUser::getId)
                .last("limit 1"));
    }

    /**
     * 创建本地密码用户。
     *
     * @param name           用户名
     * @param passwordDigest 登录密码 MD5 摘要
     * @return 用户实体
     */
    private TbUser createPasswordUser(String name, String passwordDigest) {
        TbUser user = new TbUser();
        user.setName(name);
        user.setPasswordText(PasswordCryptoUtils.encryptPasswordDigest(passwordDigest));
        user.setWxOpenid("password-" + slugify(name));
        user.setRole(USER_ROLE);
        user.setStatus("active");
        user.setSubscriptionName("基础版");
        user.setOnboardingCompleted(true);
        user.setOnboardingStep(4);
        user.setOnboardingDraftJson("{}");
        userMapper.insert(user);
        return user;
    }

    /**
     * 存量 MD5 明文摘要登录成功后升级为 SM4 密文。
     *
     * @param user           用户实体
     * @param passwordDigest 密码 MD5 摘要
     */
    private void upgradeStoredPasswordDigestIfNeeded(TbUser user, String passwordDigest) {
        if (user == null || PasswordCryptoUtils.isEncryptedPasswordDigest(user.getPasswordText())) {
            return;
        }
        TbUser update = new TbUser();
        update.setId(user.getId());
        update.setPasswordText(PasswordCryptoUtils.encryptPasswordDigest(passwordDigest));
        userMapper.updateById(update);
    }

    private List<String> permissionsForRole(String role) {
        if (WorkspaceService.ROLE_OWNER.equals(role)) {
            return List.of(
                    "workspace.manage",
                    "account.manage",
                    "content.write",
                    "material.write",
                    "publish.write",
                    "execution.read",
                    "admin.view"
            );
        }
        if (WorkspaceService.ROLE_ADMIN.equals(role)) {
            return List.of(
                    "account.manage",
                    "content.write",
                    "material.write",
                    "publish.write",
                    "execution.read"
            );
        }
        return List.of("content.write", "material.read", "execution.read");
    }

    /**
     * 序列化工作空间 shell 快照。
     *
     * @param workspace 工作空间 Shell 快照
     * @return 工作空间 shell 快照
     */
    private ObjectNode serializeWorkspaceShell(WorkspaceShellDTO workspace) {
        if (workspace == null) {
            return null;
        }
        ObjectNode result = objectNode();
        result.put("id", workspace.id());
        result.put("name", profileNormalizer.valueOrEmpty(workspace.name()));
        result.put("status", profileNormalizer.valueOrEmpty(workspace.status()));
        result.put("defaultTimezone", profileNormalizer.valueOrEmpty(workspace.defaultTimezone()));
        return result;
    }

    /**
     * 将文本转成安全标识。
     *
     * @param value 原始文本
     * @return 安全标识
     */
    private String slugify(String value) {
        String slug = NON_SLUG_CHARS.matcher(profileNormalizer.text(value).toLowerCase()).replaceAll("-");
        slug = DUPLICATE_DASH.matcher(slug).replaceAll("-");
        slug = slug.replaceAll("^-|-$", "");
        return slug.isBlank() ? "item" : slug;
    }

    /**
     * 将对象转换为长整数。
     *
     * @param value 原始值
     * @return 长整数，失败时返回 null
     */
    private Long longValue(Object value) {
        try {
            if (value instanceof Number number) {
                return number.longValue();
            }
            String text = profileNormalizer.text(value);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

}
