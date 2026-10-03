package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.publish.entity.TbPublishAdapterRuntimeStatus;
import com.pip.studio.module.publish.mapper.TbPublishAdapterRuntimeStatusMapper;
import com.pip.studio.module.publish.model.dto.PublishAdapterRuntimeStatusDTO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 适配器运行状态 Owner；不把静态代码声明伪装成健康结论。 */
@Service
@RequiredArgsConstructor
public class PublishAdapterRuntimeStatusService {
    private static final int HEARTBEAT_STALE_SECONDS = 120;

    private final TbPublishAdapterRuntimeStatusMapper statuses;
    private final PublishAdapterRegistry registry;
    private final AdminPermissionService permissions;

    public List<PublishAdapterRuntimeStatusDTO> list(CurrentUserIdentity actor) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        Map<String, List<TbPublishAdapterRuntimeStatus>> instances = statuses.selectList(
                Wrappers.<TbPublishAdapterRuntimeStatus>lambdaQuery()
                        .orderByDesc(TbPublishAdapterRuntimeStatus::getHeartbeatTime)
                        .orderByAsc(TbPublishAdapterRuntimeStatus::getAdapterKey)
                        .orderByAsc(TbPublishAdapterRuntimeStatus::getInstanceId))
                .stream().collect(Collectors.groupingBy(TbPublishAdapterRuntimeStatus::getAdapterKey));
        List<PublishAdapterRuntimeStatusDTO> result = new ArrayList<>();
        registry.descriptors().forEach(descriptor -> {
            List<TbPublishAdapterRuntimeStatus> rows = instances.getOrDefault(descriptor.adapterKey(), List.of());
            if (rows.isEmpty()) {
                result.add(toDto(descriptor.adapterKey(), null));
            } else {
                rows.stream()
                        .sorted(Comparator.comparing(TbPublishAdapterRuntimeStatus::getHeartbeatTime,
                                        Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(TbPublishAdapterRuntimeStatus::getInstanceId,
                                        Comparator.nullsLast(Comparator.naturalOrder())))
                        .map(row -> toDto(descriptor.adapterKey(), row))
                        .forEach(result::add);
            }
        });
        return result;
    }

    /**
     * 读取当前实例某个适配器最近一次心跳，供 Worker 计算连续熔断状态。
     * 该方法不做管理员权限校验，只能由受控的发布运行时调用。
     *
     * @param instanceId 实例稳定标识
     * @param adapterKey 适配器稳定键
     * @return 最近一次心跳摘要；不存在时为空
     */
    public PublishAdapterRuntimeStatusDTO current(String instanceId, String adapterKey) {
        if (instanceId == null || instanceId.isBlank() || adapterKey == null || adapterKey.isBlank()) {
            return null;
        }
        TbPublishAdapterRuntimeStatus row = statuses.selectOne(
                Wrappers.<TbPublishAdapterRuntimeStatus>lambdaQuery()
                        .eq(TbPublishAdapterRuntimeStatus::getInstanceId, instanceId)
                        .eq(TbPublishAdapterRuntimeStatus::getAdapterKey, adapterKey)
                        .orderByDesc(TbPublishAdapterRuntimeStatus::getHeartbeatTime)
                        .last("LIMIT 1"));
        return toDto(adapterKey, row);
    }

    /**
     * 由实际 Worker 心跳调用；平台管理员页面只读该事实。
     */
    @Transactional(rollbackFor = Exception.class)
    public void heartbeat(String instanceId, String adapterKey, int adapterVersion, String deployVersion, boolean ready,
            String healthStatus, String circuitState, BigDecimal failureRate, Long averageLatencyMs) {
        if (instanceId == null || instanceId.isBlank() || instanceId.length() > 128
                || registry.descriptor(adapterKey) == null
                || adapterVersion <= 0
                || deployVersion == null || deployVersion.isBlank() || deployVersion.length() > 128
                || healthStatus == null || healthStatus.isBlank() || circuitState == null || circuitState.isBlank()
                || failureRate == null || failureRate.compareTo(BigDecimal.ZERO) < 0
                || failureRate.compareTo(BigDecimal.ONE) > 0
                || averageLatencyMs == null || averageLatencyMs < 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbPublishAdapterRuntimeStatus row = new TbPublishAdapterRuntimeStatus();
        row.setId(IdWorker.getId());
        row.setInstanceId(instanceId.strip());
        row.setAdapterKey(adapterKey);
        row.setDeployVersion(deployVersion.strip());
        row.setReady(ready);
        row.setHealthStatus(healthStatus.strip());
        row.setCircuitState(circuitState.strip());
        row.setHeartbeatTime(LocalDateTime.now(ZoneOffset.UTC));
        row.setFailureRate(failureRate);
        row.setAverageLatencyMs(averageLatencyMs);
        row.setCapabilitiesJson(JsonPayloads.objectNode().put("adapterVersion", adapterVersion).toString());
        statuses.upsertHeartbeat(row);
    }

    /** 供 publish Owner 在准备/提交前读取当前适配器运行资格；不授予账号或平台权限。 */
    public boolean isReady(String adapterKey, int expectedAdapterVersion) {
        if (adapterKey == null || adapterKey.isBlank() || expectedAdapterVersion <= 0) return false;
        List<TbPublishAdapterRuntimeStatus> rows = statuses.selectList(
                Wrappers.<TbPublishAdapterRuntimeStatus>lambdaQuery()
                        .eq(TbPublishAdapterRuntimeStatus::getAdapterKey, adapterKey));
        LocalDateTime cutoff = LocalDateTime.now(ZoneOffset.UTC).minusSeconds(HEARTBEAT_STALE_SECONDS);
        return rows.stream().anyMatch(row -> Boolean.TRUE.equals(row.getReady())
                && row.getHeartbeatTime() != null
                && row.getHeartbeatTime().isAfter(cutoff)
                && adapterVersion(row.getCapabilitiesJson()) == expectedAdapterVersion
                && !"open".equalsIgnoreCase(row.getCircuitState())
                && !"down".equalsIgnoreCase(row.getHealthStatus())
                && !"unhealthy".equalsIgnoreCase(row.getHealthStatus()));
    }

    /** 读取心跳中的代码契约版本；缺失、损坏或非正数均视为未知。 */
    private int adapterVersion(String capabilitiesJson) {
        if (capabilitiesJson == null || capabilitiesJson.isBlank()) return -1;
        try {
            int version = JsonPayloads.parseJson(capabilitiesJson).path("adapterVersion").asInt(-1);
            return version > 0 ? version : -1;
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    private PublishAdapterRuntimeStatusDTO toDto(String adapterKey, TbPublishAdapterRuntimeStatus row) {
        if (row == null || row.getHeartbeatTime() == null
                || row.getHeartbeatTime().isBefore(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(HEARTBEAT_STALE_SECONDS))) {
            return new PublishAdapterRuntimeStatusDTO(adapterKey, null, null, "unknown",
                    false, null, null, row == null ? null : row.getHeartbeatTime(),
                    row == null ? null : row.getFailureRate(), row == null ? null : row.getAverageLatencyMs());
        }
        String status = !Boolean.TRUE.equals(row.getReady()) ? "degraded"
                : "open".equalsIgnoreCase(row.getCircuitState())
                        || "down".equalsIgnoreCase(row.getHealthStatus())
                        || "unhealthy".equalsIgnoreCase(row.getHealthStatus()) ? "fault"
                : "degraded".equalsIgnoreCase(row.getHealthStatus()) ? "degraded"
                : "healthy";
        return new PublishAdapterRuntimeStatusDTO(adapterKey, row.getInstanceId(), row.getDeployVersion(), status,
                Boolean.TRUE.equals(row.getReady()), row.getHealthStatus(), row.getCircuitState(),
                row.getHeartbeatTime(), row.getFailureRate(), row.getAverageLatencyMs());
    }
}
