package com.pip.studio.module.execution.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbAssistantDevice;
import com.pip.studio.module.execution.mapper.TbAssistantDeviceMapper;
import com.pip.studio.module.execution.model.dto.AssistantDeviceDTO;
import com.pip.studio.module.execution.model.dto.AssistantDeviceDTO.Agent;
import com.pip.studio.module.execution.model.form.AssistantWorkerForm;
import com.pip.studio.module.execution.model.vo.AssistantPairVO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 配对仅交换不可登录 Pip 的设备令牌。浏览器永远看不到连接器凭据。 */
@Service
@RequiredArgsConstructor
public class AssistantDeviceService {
    /** 一次性配对挑战有效期。 */
    private static final long PAIR_TTL = Duration.ofMinutes(5).toMillis();
    /** 设备绑定有效期，到期重新核对。 */
    private static final long GRANT_TTL = Duration.ofDays(30).toMillis();
    /** 心跳丢失超过 25 秒视为离线。 */
    private static final long OFFLINE = Duration.ofSeconds(25).toMillis();
    /** 复检长时间无响应后允许再试。 */
    private static final long REFRESH_TIMEOUT = Duration.ofSeconds(45).toMillis();
    /** 已实现的受控文本执行器。 */
    private static final Set<String> PROVIDERS = Set.of("codex", "claude", "deepseek");
    /** 由连接器确认的能力状态。 */
    private static final Set<String> STATES = Set.of("ready", "missing", "unauthorized", "disabled",
            "incompatible", "unverified", "error");
    /** 配对码及双方核对码使用系统安全随机源。 */
    private static final SecureRandom RANDOM = new SecureRandom();
    private final TbAssistantDeviceMapper devices;
    private final WorkspaceContextService contexts;
    private final UserReferenceService users;
    private final ObjectMapper mapper;
    private final JobService jobs;

    /** 旧库可继续使用平台助手，设备未部署时独立提示。 */
    public boolean installed() { return devices.installed(); }

    private LambdaQueryWrapper<TbAssistantDevice> owner(WorkspaceRequestContext context) {
        return new LambdaQueryWrapper<TbAssistantDevice>().eq(TbAssistantDevice::getWorkspaceId, context.getWorkspaceId())
                .eq(TbAssistantDevice::getUserId, context.getOperatorUserId());
    }

    private TbAssistantDevice row(WorkspaceRequestContext context, Long deviceId, boolean lock) {
        if (deviceId == null || !installed()) throw unavailable();
        var query = owner(context).eq(TbAssistantDevice::getId, deviceId);
        if (lock) query.last("FOR UPDATE");
        var row = devices.selectOne(query);
        if (row == null) throw unavailable();
        return row;
    }

    /** 查询本人已配对和待确认的设备，隐藏其他成员信息。 */
    public List<AssistantDeviceDTO> list(WorkspaceRequestContext ctx) {
        return devices.selectList(owner(ctx).ne(TbAssistantDevice::getStatus, "revoked")
                .and(q -> q.eq(TbAssistantDevice::getStatus, "paired").or()
                        .gt(TbAssistantDevice::getExpiresAt, System.currentTimeMillis()))
                .orderByDesc(TbAssistantDevice::getId).last("LIMIT 20")).stream().map(this::view).toList();
    }

    private AssistantDeviceDTO view(TbAssistantDevice row) {
        long now = System.currentTimeMillis();
        String state = row.getExpiresAt() <= now ? "expired" : row.getStatus();
        boolean online = "paired".equals(state) && row.getLastSeenAt() != null && now - row.getLastSeenAt() < OFFLINE;
        boolean refreshing = row.getRefreshAt() != null && now - row.getRefreshAt() < REFRESH_TIMEOUT
                && (row.getCheckedAt() == null || row.getRefreshAt() > row.getCheckedAt());
        return new AssistantDeviceDTO(row.getId().toString(), row.getAlias(), state, online,
                "proposed".equals(state) ? row.getVerification() : null, row.getExpiresAt(), row.getLastSeenAt(),
                row.getCheckedAt(), refreshing, agents(row));
    }

    private List<Agent> agents(TbAssistantDevice row) {
        if (row.getCapabilities() == null) return List.of();
        try {
            return mapper.readValue(row.getCapabilities(), new TypeReference<List<Agent>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    /** 保存偏好只核实本人已配对的设备，离线不影响本次选择其他执行器。 */
    public void requirePaired(WorkspaceRequestContext ctx, Long deviceId) {
        if (!"paired".equals(view(row(ctx, deviceId, false)).status())) throw unavailable();
    }

    /** 在已有请求中重新检查本机目标及授权。执行和完成时持有设备行锁直到业务提交。 */
    public AssistantDeviceDTO require(WorkspaceRequestContext ctx, Long id, String provider, boolean lock) {
        var target = view(row(ctx, id, lock));
        if (!target.online() || target.refreshing() || target.agents().stream().noneMatch(agent ->
                agent.provider().equals(provider) && "ready".equals(agent.status()))) throw unavailable();
        return target;
    }

    /** 为当前操作者生成五分钟一次性配对码，未配对记录限制并发数。 */
    @Transactional(rollbackFor = Exception.class)
    public AssistantPairVO pair(WorkspaceRequestContext ctx) {
        if (!installed()) throw unavailable();
        contexts.resolveExecution(ctx.getWorkspaceId(), ctx.getOperatorUserId(), "assistant", ctx.getTraceId(),
                WorkspacePermissionEnum.CONTENT_WRITE);
        jobs.lockJobCreation("assistant-device", ctx.getWorkspaceId() + ":" + ctx.getOperatorUserId());
        long now = System.currentTimeMillis();
        if (devices.selectCount(owner(ctx).ne(TbAssistantDevice::getStatus, "revoked")
                .gt(TbAssistantDevice::getExpiresAt, now)) >= 12)
            throw new BusinessException(Code.ASSISTANT_PAIR_INVALID, "请先解除不用的电脑或等待旧配对码过期");
        byte[] random = new byte[12];
        RANDOM.nextBytes(random);
        String challenge = HexFormat.of().withUpperCase().formatHex(random);
        var device = new TbAssistantDevice();
        device.setWorkspaceId(ctx.getWorkspaceId());
        device.setUserId(ctx.getOperatorUserId());
        device.setStatus("pending");
        device.setChallengeHash(DigestUtil.sha256Hex(challenge));
        device.setExpiresAt(now + PAIR_TTL);
        devices.insert(device);
        return new AssistantPairVO(device.getId().toString(), challenge, device.getExpiresAt());
    }

    /** 网页本人确认电脑显示的短码、请求复检或撤销。撤销后原凭据和所有未完成写入立即失效。 */
    @Transactional(rollbackFor = Exception.class)
    public AssistantDeviceDTO update(WorkspaceRequestContext ctx, Long id, String action, String verification) {
        var device = row(ctx, id, true);
        long now = System.currentTimeMillis();
        switch (action) {
            case "confirm" -> {
                if (!"proposed".equals(device.getStatus()) || now >= device.getExpiresAt()
                        || verification == null || !verification.equals(device.getVerification())) throw invalidPair();
                contexts.resolveExecution(ctx.getWorkspaceId(), ctx.getOperatorUserId(), "assistant", ctx.getTraceId(),
                        WorkspacePermissionEnum.CONTENT_WRITE);
                device.setStatus("paired");
                device.setExpiresAt(now + GRANT_TTL);
            }
            case "refresh" -> {
                var current = view(device);
                if (!current.online()) throw unavailable();
                if (!current.refreshing()) device.setRefreshAt(now);
            }
            case "revoke" -> {
                device.setStatus("revoked");
                device.setCredentialHash(DigestUtil.sha256Hex(java.util.UUID.randomUUID().toString()));
                device.setCapabilities("[]");
            }
            default -> throw invalidPair();
        }
        save(device);
        return view(device);
    }

    /** 连接器持有随机设备凭据，首次出示一次性配对码后须等待网页用户确认。 */
    @Transactional(rollbackFor = Exception.class)
    public Connection connect(String token, AssistantWorkerForm input) {
        if (input == null || input.action() == null || token == null || !token.matches("[a-f0-9]{64}") || !installed())
            throw unavailable();
        long now = System.currentTimeMillis();
        String digest = DigestUtil.sha256Hex(token);
        boolean joining = "join".equals(input.action());
        var lookup = new LambdaQueryWrapper<TbAssistantDevice>();
        if (joining) {
            if (input.code() == null || !input.code().matches("[A-F0-9]{24}") || input.name() == null
                    || !input.name().matches("[\\p{L}\\p{N} ._()’-]{1,60}") || input.name().isBlank()) throw invalidPair();
            lookup.eq(TbAssistantDevice::getChallengeHash, DigestUtil.sha256Hex(input.code()))
                    .eq(TbAssistantDevice::getStatus, "pending");
        } else lookup.eq(TbAssistantDevice::getCredentialHash, digest);
        var device = devices.selectOne(lookup.last("FOR UPDATE"));
        if (device == null || now >= device.getExpiresAt() || "revoked".equals(device.getStatus())) {
            throw joining ? invalidPair() : unavailable();
        }
        if (users.activeAccessIdentity(device.getUserId(), false) == null) throw unavailable();
        var ctx = contexts.resolveExecution(device.getWorkspaceId(), device.getUserId(), "assistant-device",
                null, WorkspacePermissionEnum.CONTENT_WRITE);
        if (joining) {
            device.setAlias(input.name());
            device.setCredentialHash(digest);
            device.setStatus("proposed");
            device.setVerification(String.format(java.util.Locale.ROOT, "%06d", RANDOM.nextInt(1000000)));
            save(device);
        } else if ("paired".equals(device.getStatus())) {
            boolean report = input.agents() != null;
            if (report && Objects.equals(Objects.requireNonNullElse(input.refreshAt(), 0L),
                    Objects.requireNonNullElse(device.getRefreshAt(), 0L))) {
                validate(input.agents());
                device.setCapabilities(mapper.valueToTree(input.agents()).toString());
                device.setCheckedAt(now);
            }
            if (report || device.getLastSeenAt() == null || now - device.getLastSeenAt() > 5000) {
                device.setLastSeenAt(now);
                save(device);
            }
        } else if (!"proposed".equals(device.getStatus())) throw unavailable();
        return new Connection(ctx, view(device), device.getRefreshAt());
    }

    private void validate(List<Agent> agents) {
        var seen = new HashSet<String>();
        if (agents.size() > PROVIDERS.size()) throw unavailable();
        for (var agent : agents) {
            if (agent == null || agent.provider() == null || !PROVIDERS.contains(agent.provider())
                    || !seen.add(agent.provider()) || agent.status() == null || !STATES.contains(agent.status())
                    || agent.version() != null && !agent.version().matches("[0-9A-Za-z._+-]{0,48}")
                    || agent.model() != null && !agent.model().matches("[0-9A-Za-z._:/+-]{0,96}")) throw unavailable();
        }
    }

    private void save(TbAssistantDevice device) {
        if (devices.updateById(device) != 1) throw unavailable();
    }

    private BusinessException invalidPair() { return new BusinessException(Code.ASSISTANT_PAIR_INVALID); }
    private BusinessException unavailable() { return new BusinessException(Code.ASSISTANT_DEVICE_UNAVAILABLE); }

    /** 仅在设备专用服务内部传递，不授予普通 HTTP 会话。 */
    public record Connection(WorkspaceRequestContext context, AssistantDeviceDTO device, Long refreshAt) {}
}
