package com.pip.studio.module.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.IpUtils;
import com.pip.studio.common.util.PasswordCryptoUtils;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.entity.TbUserDevice;
import com.pip.studio.module.user.entity.TbWorkspaceInviteRecord;
import com.pip.studio.module.user.mapper.TbUserDeviceMapper;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.mapper.TbWorkspaceInviteRecordMapper;
import com.pip.studio.module.user.model.form.UserAccountProfileUpdateForm;
import com.pip.studio.module.user.model.form.UserSocialBindForm;
import com.pip.studio.module.user.model.vo.UserAccountMutationVO;
import com.pip.studio.module.user.model.vo.UserDeviceOfflineVO;
import com.pip.studio.module.user.model.vo.UserDeviceVO;
import com.pip.studio.module.user.model.vo.UserInviteRecordVO;
import com.pip.studio.module.user.model.vo.UserInviteRecordsVO;
import com.pip.studio.module.user.model.vo.UserShellUserVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import static com.pip.studio.common.util.TextValues.blankDefault;
import static com.pip.studio.common.util.TextValues.trimToEmpty;

/**
 * 我的账户服务，负责个人资料、安全绑定、设备和邀请记录。
 */
@Service
@RequiredArgsConstructor
public class UserAccountService {

    /**
     * 用户正常状态。
     */
    private static final String STATUS_ACTIVE = "active";
    /**
     * 用户注销状态。
     */
    private static final String STATUS_DEACTIVATED = "deactivated";
    /**
     * 设备离线状态。
     */
    private static final String STATUS_INACTIVE = "inactive";
    /**
     * 微信社交平台标识。
     */
    private static final String PROVIDER_WECHAT = "wechat";
    /**
     * QQ 社交平台标识。
     */
    private static final String PROVIDER_QQ = "qq";
    /**
     * 账户页日期时间输出格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TbUserMapper userMapper;
    private final TbUserDeviceMapper userDeviceMapper;
    private final TbWorkspaceInviteRecordMapper inviteRecordMapper;
    private final AuthSessionService authSessionService;
    private final WorkspaceService workspaceService;

    /**
     * 构造设置页使用的用户账户快照，并携带当前 Workspace 的邀请链接。
     *
     * @param userId 当前用户 ID
     * @return 用户账户快照
     */
    public UserShellUserVO accountShellUser(Long userId) {
        TbUser user = requireActiveUser(userId);
        return UserShellUserVO.builder()
                .id(user.getId())
                .name(text(user.getName()))
                .username(text(user.getName()))
                .nickname(text(user.getNickname()))
                .role(blankDefault(user.getRole(), "user"))
                .status(blankDefault(user.getStatus(), STATUS_ACTIVE))
                .avatarUrl(text(user.getAvatarUrl()))
                .phone(text(user.getPhone()))
                .email(text(user.getEmail()))
                .intro(text(user.getIntro()))
                .subscriptionName(blankDefault(user.getSubscriptionName(), "基础版"))
                .subscriptionExpiresAt(text(user.getSubscriptionExpiresAt()))
                .inviteLink(inviteLink(userId))
                .wechatOpenId(text(user.getWxOpenid()))
                .wechatName(text(user.getWechatName()))
                .qqOpenId(text(user.getQqOpenid()))
                .qqName(text(user.getQqName()))
                .build();
    }

    /**
     * 更新当前用户账户资料。
     *
     * @param userId 当前用户 ID
     * @param form   资料更新请求
     * @return 更新结果
     */
    @Transactional(rollbackFor = Exception.class)
    public UserAccountMutationVO updateAccountProfile(Long userId, UserAccountProfileUpdateForm form) {
        TbUser user = requireActiveUser(userId);
        if (form == null) {
            throw new BusinessException(Code.USER_PROFILE_INVALID);
        }
        TbUser update = new TbUser();
        update.setId(user.getId());
        boolean changed = false;

        String nextNickname = text(form.getNickname());
        if (!nextNickname.isBlank()) {
            update.setNickname(nextNickname);
            changed = true;
        }
        String avatarUrl = text(form.getAvatarUrl());
        if (!avatarUrl.isBlank()) {
            update.setAvatarUrl(avatarUrl);
            changed = true;
        }
        String phone = text(form.getPhone());
        if (!phone.isBlank()) {
            update.setPhone(phone);
            changed = true;
        }
        String email = text(form.getEmail());
        if (!email.isBlank()) {
            update.setEmail(email);
            changed = true;
        }
        String intro = text(form.getIntro());
        if (!intro.isBlank()) {
            update.setIntro(intro);
            changed = true;
        }
        String nextPassword = text(form.getPassword());
        if (!nextPassword.isBlank()) {
            String passwordDigest = PasswordCryptoUtils.normalizePasswordDigest(nextPassword);
            if (passwordDigest.isBlank()) {
                throw new BusinessException(Code.USER_PROFILE_INVALID);
            }
            update.setPasswordText(PasswordCryptoUtils.encryptPasswordDigest(passwordDigest));
            changed = true;
        }
        if (!changed) {
            throw new BusinessException(Code.USER_PROFILE_INVALID);
        }
        userMapper.updateById(update);
        return mutation("账户资料已更新");
    }

    /**
     * 绑定或解绑当前用户的社交账号状态。
     *
     * @param userId 当前用户 ID
     * @param form   社交绑定请求
     * @return 操作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public UserAccountMutationVO updateSocialBinding(Long userId, UserSocialBindForm form) {
        requireActiveUser(userId);
        String provider = text(form == null ? null : form.getProvider()).toLowerCase();
        boolean bind = form == null || form.getBind() == null || Boolean.TRUE.equals(form.getBind());
        if (!PROVIDER_WECHAT.equals(provider) && !PROVIDER_QQ.equals(provider)) {
            throw new BusinessException(Code.USER_ACCOUNT_ACTION_INVALID);
        }
        if (PROVIDER_WECHAT.equals(provider)) {
            updateWechatBinding(userId, bind, form);
            return mutation(bind ? "微信已绑定" : "微信已解绑");
        }
        updateQqBinding(userId, bind, form);
        return mutation(bind ? "QQ 已绑定" : "QQ 已解绑");
    }

    /**
     * 记录当前设备活跃状态并返回用户设备列表。
     *
     * @param userId 当前用户 ID
     * @return 设备列表
     */
    public List<UserDeviceVO> listDevices(Long userId) {
        requireActiveUser(userId);
        recordCurrentDevice(userId);
        return userDeviceMapper.selectList(new LambdaQueryWrapper<TbUserDevice>()
                        .eq(TbUserDevice::getUserId, userId)
                        .orderByDesc(TbUserDevice::getCurrent)
                        .orderByDesc(TbUserDevice::getLastActiveTime)
                        .orderByDesc(TbUserDevice::getId))
                .stream()
                .map(this::toDeviceVO)
                .toList();
    }

    /**
     * 下线当前用户除当前会话外的其他设备。
     *
     * @param userId 当前用户 ID
     * @return 下线结果
     */
    @Transactional(rollbackFor = Exception.class)
    public UserDeviceOfflineVO offlineOtherDevices(Long userId) {
        requireActiveUser(userId);
        String currentDigest = tokenDigest(authSessionService.currentTokenValue());
        int tokenCount = authSessionService.logoutOtherTokens(userId);
        int rowCount = userDeviceMapper.update(null, new LambdaUpdateWrapper<TbUserDevice>()
                .eq(TbUserDevice::getUserId, userId)
                .eq(TbUserDevice::getStatus, STATUS_ACTIVE)
                .ne(!currentDigest.isBlank(), TbUserDevice::getTokenDigest, currentDigest)
                .set(TbUserDevice::getStatus, STATUS_INACTIVE)
                .set(TbUserDevice::getCurrent, false)
                .set(TbUserDevice::getUpdateUserId, userId));
        int offlineCount = Math.max(tokenCount, rowCount);
        return UserDeviceOfflineVO.builder()
                .ok(true)
                .offlineCount(offlineCount)
                .message(offlineCount > 0 ? "其他设备已下线" : "暂无其他在线设备")
                .build();
    }

    /**
     * 查询当前用户在当前 Workspace 下的邀请记录。
     *
     * @param userId 当前用户 ID
     * @return 邀请记录列表
     */
    public UserInviteRecordsVO inviteRecords(Long userId) {
        requireActiveUser(userId);
        WorkspaceShellDTO workspace = workspaceService.ensureDefaultWorkspaceShell(userId, null);
        List<UserInviteRecordVO> records = inviteRecordMapper.selectList(new LambdaQueryWrapper<TbWorkspaceInviteRecord>()
                        .eq(TbWorkspaceInviteRecord::getWorkspaceId, workspace.id())
                        .eq(TbWorkspaceInviteRecord::getInviterUserId, userId)
                        .orderByDesc(TbWorkspaceInviteRecord::getCreateTime)
                        .orderByDesc(TbWorkspaceInviteRecord::getId))
                .stream()
                .map(this::toInviteRecordVO)
                .toList();
        return UserInviteRecordsVO.builder()
                .inviteLink(inviteLink(userId))
                .records(records)
                .build();
    }

    /**
     * 注销当前用户登录身份，保留必要审计和业务历史数据。
     *
     * @param userId 当前用户 ID
     * @return 操作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public UserAccountMutationVO deactivateAccount(Long userId) {
        TbUser user = requireActiveUser(userId);
        userMapper.update(null, new LambdaUpdateWrapper<TbUser>()
                .eq(TbUser::getId, user.getId())
                .set(TbUser::getStatus, STATUS_DEACTIVATED)
                .set(TbUser::getUpdateTime, LocalDateTime.now()));
        userDeviceMapper.update(null, new LambdaUpdateWrapper<TbUserDevice>()
                .eq(TbUserDevice::getUserId, userId)
                .set(TbUserDevice::getStatus, STATUS_INACTIVE)
                .set(TbUserDevice::getCurrent, false)
                .set(TbUserDevice::getUpdateUserId, userId));
        authSessionService.logoutAllTokens(userId);
        return mutation("账号已注销");
    }

    /**
     * 记录当前请求对应的设备活跃状态。
     *
     * @param userId 当前用户 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordCurrentDevice(Long userId) {
        if (userId == null) {
            return;
        }
        HttpServletRequest request = currentRequest();
        String tokenDigest = tokenDigest(authSessionService.currentTokenValue());
        String deviceKey = tokenDigest.isBlank() ? deviceDigest(request) : tokenDigest;
        if (deviceKey.isBlank()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        userDeviceMapper.update(null, new LambdaUpdateWrapper<TbUserDevice>()
                .eq(TbUserDevice::getUserId, userId)
                .set(TbUserDevice::getCurrent, false)
                .set(TbUserDevice::getUpdateUserId, userId));
        TbUserDevice device = userDeviceMapper.selectOne(new LambdaQueryWrapper<TbUserDevice>()
                .eq(TbUserDevice::getUserId, userId)
                .eq(TbUserDevice::getDeviceKey, deviceKey)
                .last("limit 1"));
        if (device == null) {
            device = new TbUserDevice();
            device.setUserId(userId);
            device.setDeviceKey(deviceKey);
            device.setDeviceName(deviceName(request));
            device.setIpAddress(request == null ? "" : IpUtils.getClientIp(request));
            device.setUserAgent(request == null ? "" : text(request.getHeader("User-Agent")));
            device.setTokenDigest(tokenDigest);
            device.setCurrent(true);
            device.setStatus(STATUS_ACTIVE);
            device.setLastLoginTime(now);
            device.setLastActiveTime(now);
            device.setMetaJson("{}");
            device.setCreateUserId(userId);
            device.setUpdateUserId(userId);
            userDeviceMapper.insert(device);
            return;
        }
        TbUserDevice update = new TbUserDevice();
        update.setId(device.getId());
        update.setDeviceName(deviceName(request));
        update.setIpAddress(request == null ? "" : IpUtils.getClientIp(request));
        update.setUserAgent(request == null ? "" : text(request.getHeader("User-Agent")));
        update.setTokenDigest(tokenDigest);
        update.setCurrent(true);
        update.setStatus(STATUS_ACTIVE);
        update.setLastActiveTime(now);
        update.setUpdateUserId(userId);
        userDeviceMapper.updateById(update);
    }

    private void updateWechatBinding(Long userId, boolean bind, UserSocialBindForm form) {
        LambdaUpdateWrapper<TbUser> update = new LambdaUpdateWrapper<TbUser>()
                .eq(TbUser::getId, userId);
        if (bind) {
            update.set(TbUser::getWxOpenid, blankDefault(text(form == null ? null : form.getOpenId()), "manual_wechat_" + userId));
            update.set(TbUser::getWechatName, blankDefault(text(form == null ? null : form.getDisplayName()), "微信用户"));
        } else {
            update.set(TbUser::getWxOpenid, null);
            update.set(TbUser::getWechatName, null);
        }
        userMapper.update(null, update);
    }

    private void updateQqBinding(Long userId, boolean bind, UserSocialBindForm form) {
        LambdaUpdateWrapper<TbUser> update = new LambdaUpdateWrapper<TbUser>()
                .eq(TbUser::getId, userId);
        if (bind) {
            update.set(TbUser::getQqOpenid, blankDefault(text(form == null ? null : form.getOpenId()), "manual_qq_" + userId));
            update.set(TbUser::getQqName, blankDefault(text(form == null ? null : form.getDisplayName()), "QQ 用户"));
        } else {
            update.set(TbUser::getQqOpenid, null);
            update.set(TbUser::getQqName, null);
        }
        userMapper.update(null, update);
    }

    private UserAccountMutationVO mutation(String message) {
        return UserAccountMutationVO.builder()
                .ok(true)
                .message(message)
                .build();
    }

    private TbUser requireActiveUser(Long userId) {
        if (userId == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        TbUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        if (STATUS_DEACTIVATED.equals(user.getStatus())) {
            throw new BusinessException(Code.NOT_LOGIN);
        }
        return user;
    }

    private String inviteLink(Long userId) {
        WorkspaceShellDTO workspace = workspaceService.ensureDefaultWorkspaceShell(userId, null);
        return requestOrigin() + "/#/invite?code=" + inviteCode(workspace.id(), userId);
    }

    private String inviteCode(Long workspaceId, Long userId) {
        String digest = sha256Hex("workspace:" + workspaceId + ":user:" + userId);
        return digest.substring(0, 18);
    }

    private UserDeviceVO toDeviceVO(TbUserDevice device) {
        return UserDeviceVO.builder()
                .id(device.getId())
                .deviceName(text(device.getDeviceName()))
                .ipAddress(text(device.getIpAddress()))
                .current(Boolean.TRUE.equals(device.getCurrent()))
                .status(text(device.getStatus()))
                .lastActiveAt(format(device.getLastActiveTime()))
                .build();
    }

    private UserInviteRecordVO toInviteRecordVO(TbWorkspaceInviteRecord record) {
        return UserInviteRecordVO.builder()
                .id(record.getId())
                .workspaceId(record.getWorkspaceId())
                .inviteeUserId(record.getInviteeUserId())
                .inviteeName(text(record.getInviteeName()))
                .status(text(record.getStatus()))
                .joinedAt(format(record.getJoinedTime()))
                .createdAt(format(record.getCreateTime()))
                .build();
    }

    private String requestOrigin() {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return "";
        }
        String forwardedProto = text(request.getHeader("X-Forwarded-Proto"));
        String forwardedHost = text(request.getHeader("X-Forwarded-Host"));
        String proto = forwardedProto.isBlank() ? request.getScheme() : forwardedProto.split(",")[0].trim();
        String host = forwardedHost.isBlank() ? text(request.getHeader("Host")) : forwardedHost.split(",")[0].trim();
        if (host.isBlank()) {
            int port = request.getServerPort();
            boolean defaultPort = ("http".equals(proto) && port == 80) || ("https".equals(proto) && port == 443);
            host = request.getServerName() + (defaultPort ? "" : ":" + port);
        }
        return proto + "://" + host + request.getContextPath();
    }

    private HttpServletRequest currentRequest() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return null;
        }
        return attributes.getRequest();
    }

    private String deviceName(HttpServletRequest request) {
        String userAgent = request == null ? "" : text(request.getHeader("User-Agent"));
        if (userAgent.isBlank()) {
            return "当前浏览器";
        }
        String browser = userAgent.contains("Edg/") ? "Microsoft Edge"
                : userAgent.contains("Chrome/") ? "Chrome"
                : userAgent.contains("Safari/") ? "Safari"
                : userAgent.contains("Firefox/") ? "Firefox"
                : "浏览器";
        String system = userAgent.contains("Mac OS X") ? "macOS"
                : userAgent.contains("Windows") ? "Windows"
                : userAgent.contains("Android") ? "Android"
                : userAgent.contains("iPhone") || userAgent.contains("iPad") ? "iOS"
                : "Web";
        return browser + " " + system;
    }

    private String deviceDigest(HttpServletRequest request) {
        if (request == null) {
            return "";
        }
        return sha256Hex(text(request.getHeader("User-Agent")) + "|" + IpUtils.getClientIp(request));
    }

    private String tokenDigest(String token) {
        String text = text(token);
        return text.isBlank() ? "" : sha256Hex("token:" + text);
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text(value).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", exception);
        }
    }

    private String format(LocalDateTime value) {
        return value == null ? "" : DATE_TIME_FORMATTER.format(value);
    }

    private String text(Object value) {
        return trimToEmpty(value == null ? "" : String.valueOf(value));
    }
}
