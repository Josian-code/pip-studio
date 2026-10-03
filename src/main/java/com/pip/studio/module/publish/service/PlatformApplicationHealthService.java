package com.pip.studio.module.publish.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.account.model.dto.PlatformApplicationHealthInputDTO;
import com.pip.studio.module.account.service.PlatformApplicationRuntimeService;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.external.publish.client.PlatformApplicationProbe;
import com.pip.studio.module.external.publish.client.PlatformApplicationProbeRegistry;
import com.pip.studio.module.external.publish.model.dto.PlatformApplicationProbeRequestDTO;
import com.pip.studio.module.external.publish.model.dto.PlatformApplicationProbeResultDTO;
import com.pip.studio.module.publish.model.dto.PlatformApplicationHealthDTO;
import com.pip.studio.module.publish.model.dto.PublishAdapterRuntimeStatusDTO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum.CONFIGURED;
import static com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum.FIXED;

/** 平台应用诊断 Owner；只组合配置、代码心跳和明确的未知/未评估状态。 */
@Service
@RequiredArgsConstructor
public class PlatformApplicationHealthService {
    private static final long PROBE_CACHE_TTL_SECONDS = 30;
    private static final int PROBE_CACHE_MAX_SIZE = 4096;
    private static final String CLIENT_HANDOFF = "clientHandoff";
    private static final String READY = "ready";
    private static final String DISABLED = "disabled";
    private static final String MISSING_CREDENTIAL = "missingCredential";
    private static final String HEALTHY = "healthy";
    private static final String DEGRADED = "degraded";
    private static final String FAULT = "fault";
    private static final String UNKNOWN = "unknown";
    private static final String UNAVAILABLE = "unavailable";
    private static final String NOT_EVALUATED = "notEvaluated";
    private static final String NOT_DEPLOYED = "第三方平台探测器尚未部署";
    private static final String ACCOUNT_NOT_EVALUATED = "后台聚合诊断不读取 Workspace 账号授权";
    private static final Set<String> PROBE_STATUSES = Set.of(HEALTHY, DEGRADED, FAULT, UNKNOWN, UNAVAILABLE,
            NOT_EVALUATED);

    private final PlatformApplicationRuntimeService applications;
    private final PublishAdapterRuntimeStatusService adapterRuntime;
    private final PublishAdapterRegistry adapters;
    private final PlatformApplicationProbeRegistry probes;
    private final AdminPermissionService permissions;
    /**
     * 探测结果是短期运行事实，不是业务事实。缓存键包含应用版本，保存配置后自然失效，
     * 不把凭据引用或凭据正文放进键中。
     */
    private final Cache<String, PlatformApplicationProbeResultDTO> probeCache = Caffeine.newBuilder()
            .maximumSize(PROBE_CACHE_MAX_SIZE)
            .expireAfterWrite(PROBE_CACHE_TTL_SECONDS, TimeUnit.SECONDS)
            .build();
    private final ConcurrentHashMap<String, Object> probeLocks = new ConcurrentHashMap<>();

    /**
     * 分页读取平台应用健康诊断；仅通过已部署的受控探测器发起有限外部请求，
     * 不读取租户账号正文。
     *
     * @param actor 当前管理员
     * @param platformKey 可选平台稳定键
     * @param query 可选应用键或名称
     * @param page 数据库页码
     * @param pageSize 数据库页大小
     * @return 配置、适配器、账号授权和第三方探测四层状态
     */
    public PageResponseVO<PlatformApplicationHealthDTO> page(CurrentUserIdentity actor, String platformKey,
            String query, int page, int pageSize) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        var source = applications.healthPage(platformKey, query, page, pageSize);
        Map<String, List<PublishAdapterRuntimeStatusDTO>> runtime = adapterRuntime.list(actor).stream()
                .collect(Collectors.groupingBy(PublishAdapterRuntimeStatusDTO::adapterKey));
        return new PageResponseVO<>(source.getRecords().stream()
                .map(value -> diagnose(value, runtime, false)).toList(), source.getTotalCount());
    }

    /**
     * 对指定平台接入应用执行一次受控探测；该动作不改变账号授权或发布状态。
     *
     * @param actor 当前管理员
     * @param applicationId 平台接入应用主键
     * @return 探测后的分层诊断
     */
    public PlatformApplicationHealthDTO probe(CurrentUserIdentity actor, Long applicationId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        var application = applications.healthInput(applicationId);
        Map<String, List<PublishAdapterRuntimeStatusDTO>> runtime = adapterRuntime.list(actor).stream()
                .collect(Collectors.groupingBy(PublishAdapterRuntimeStatusDTO::adapterKey));
        return diagnose(application, runtime, true);
    }

    private PlatformApplicationHealthDTO diagnose(PlatformApplicationHealthInputDTO application,
            Map<String, List<PublishAdapterRuntimeStatusDTO>> runtime, boolean forceProbe) {
        boolean handoff = CLIENT_HANDOFF.equals(application.authType());
        boolean credentialPresent = application.credentialRef() != null
                && !application.credentialRef().isBlank();
        String configurationStatus = DISABLED.equals(application.status()) ? DISABLED
                : !handoff && !credentialPresent ? MISSING_CREDENTIAL : READY;

        List<String> adapterKeys = adapters.descriptors().stream()
                .filter(descriptor -> descriptor.combinations().stream().anyMatch(combination ->
                        combination.identityMode() == FIXED
                                && combination.platformKeys().contains(application.platformKey())))
                .map(value -> value.adapterKey())
                .sorted()
                .toList();
        List<String> configuredAdapterKeys = adapters.descriptors().stream()
                .filter(descriptor -> descriptor.combinations().stream().anyMatch(combination ->
                        combination.identityMode() == CONFIGURED))
                .map(value -> value.adapterKey())
                .sorted()
                .toList();
        List<PublishAdapterRuntimeStatusDTO> matched = adapterKeys.stream()
                .map(runtime::get).filter(Objects::nonNull).flatMap(List::stream).toList();
        String adapterStatus = adapterStatus(adapterKeys, matched);
        String heartbeatAt = matched.stream().map(PublishAdapterRuntimeStatusDTO::heartbeatTime)
                .filter(Objects::nonNull).max(Comparator.naturalOrder()).map(Object::toString).orElse(null);
        PlatformApplicationProbeResultDTO probe = probe(application, configurationStatus, forceProbe);
        String providerProbeStatus = probe.status();
        String blockedReason = blockedReason(configurationStatus, adapterKeys, configuredAdapterKeys,
                adapterStatus, probe);
        String overallStatus = overall(configurationStatus, adapterStatus, providerProbeStatus);
        return new PlatformApplicationHealthDTO(application.id(), application.platformKey(),
                application.applicationKey(), application.applicationName(), application.authType(),
                configurationStatus, credentialPresent, adapterKeys, configuredAdapterKeys, adapterStatus, heartbeatAt,
                NOT_EVALUATED, providerProbeStatus, probe.reasonCode(),
                probe.checkedAtUtc() == null ? null : probe.checkedAtUtc().toString(), overallStatus,
                blockedReason == null ? ACCOUNT_NOT_EVALUATED + "；" + probe.message()
                        : blockedReason + "；" + ACCOUNT_NOT_EVALUATED + "；" + probe.message(),
                application.version());
    }

    private PlatformApplicationProbeResultDTO probe(PlatformApplicationHealthInputDTO application,
            String configurationStatus, boolean forceProbe) {
        if (!READY.equals(configurationStatus) || CLIENT_HANDOFF.equals(application.authType())) {
            return new PlatformApplicationProbeResultDTO(NOT_EVALUATED, "probe_not_applicable",
                    "当前应用状态不适合服务端探测", null);
        }
        String cacheKey = application.id() + ":" + application.version();
        PlatformApplicationProbeResultDTO cached = probeCache.getIfPresent(cacheKey);
        if (!forceProbe && cached != null) return cached;
        Object lock = probeLocks.computeIfAbsent(cacheKey, ignored -> new Object());
        try {
            synchronized (lock) {
                cached = probeCache.getIfPresent(cacheKey);
                if (!forceProbe && cached != null) return cached;
                PlatformApplicationProbeResultDTO result = probeOnce(application);
                probeCache.put(cacheKey, result);
                return result;
            }
        } finally {
            probeLocks.remove(cacheKey, lock);
        }
    }

    private PlatformApplicationProbeResultDTO probeOnce(PlatformApplicationHealthInputDTO application) {
        PlatformApplicationProbeRequestDTO request = new PlatformApplicationProbeRequestDTO(application.id(),
                application.platformKey(), application.applicationKey(), application.authType(),
                application.credentialRef());
        PlatformApplicationProbe probe = probes.find(request);
        if (probe == null) {
            return new PlatformApplicationProbeResultDTO(UNAVAILABLE, "probe_not_deployed",
                    NOT_DEPLOYED, null);
        }
        try {
            PlatformApplicationProbeResultDTO result = probe.probe(request);
            return result == null
                    ? new PlatformApplicationProbeResultDTO(UNKNOWN, "probe_empty_result", "探测器未返回结果", null)
                    : sanitize(result);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return new PlatformApplicationProbeResultDTO(UNKNOWN, "probe_interrupted", "探测被中断", null);
        } catch (RuntimeException failure) {
            return new PlatformApplicationProbeResultDTO(UNKNOWN, "probe_failed", "探测器执行失败", null);
        }
    }

    private PlatformApplicationProbeResultDTO sanitize(PlatformApplicationProbeResultDTO result) {
        if (!PROBE_STATUSES.contains(result.status())) {
            return new PlatformApplicationProbeResultDTO(UNKNOWN, "probe_invalid_status", "探测器返回状态无效",
                    result.checkedAtUtc());
        }
        String reasonCode = result.reasonCode() == null || result.reasonCode().isBlank()
                ? "probe_unspecified" : result.reasonCode().strip();
        String message = result.message() == null || result.message().isBlank()
                ? "平台应用探测完成" : result.message().strip();
        return new PlatformApplicationProbeResultDTO(result.status(), reasonCode, message, result.checkedAtUtc());
    }

    private String adapterStatus(List<String> keys, List<PublishAdapterRuntimeStatusDTO> statuses) {
        if (keys.isEmpty()) return UNKNOWN;
        if (statuses.isEmpty()) return UNKNOWN;
        boolean healthy = statuses.stream().anyMatch(value -> HEALTHY.equals(value.status()));
        boolean fault = statuses.stream().anyMatch(value -> FAULT.equals(value.status()));
        boolean degraded = statuses.stream().anyMatch(value -> DEGRADED.equals(value.status()));
        boolean unknown = statuses.stream().anyMatch(value -> UNKNOWN.equals(value.status()));
        if (healthy && (fault || degraded || unknown)) return DEGRADED;
        if (healthy) return HEALTHY;
        if (fault && statuses.stream().allMatch(value -> FAULT.equals(value.status()))) return FAULT;
        return DEGRADED;
    }

    private String blockedReason(String configurationStatus, List<String> adapterKeys,
            List<String> configuredAdapterKeys, String adapterStatus, PlatformApplicationProbeResultDTO probe) {
        if (DISABLED.equals(configurationStatus)) return "平台接入应用已停用";
        if (MISSING_CREDENTIAL.equals(configurationStatus)) return "服务端应用缺少受控凭据引用";
        if (adapterKeys.isEmpty() && configuredAdapterKeys.isEmpty()) return "当前平台没有适配器声明";
        if (adapterKeys.isEmpty() && !configuredAdapterKeys.isEmpty()) return "存在配置型适配器，需由场景规则绑定协议";
        if (Set.of(FAULT, DEGRADED, UNKNOWN).contains(adapterStatus)) return "适配器当前不可确认可用";
        if (UNAVAILABLE.equals(probe.status())) return "当前授权方式没有已部署的平台探测器";
        if (FAULT.equals(probe.status())) return "第三方应用探测失败";
        return null;
    }

    private String overall(String configurationStatus, String adapterStatus, String providerProbeStatus) {
        if (DISABLED.equals(configurationStatus) || MISSING_CREDENTIAL.equals(configurationStatus)
                || FAULT.equals(adapterStatus) || FAULT.equals(providerProbeStatus)
                || UNAVAILABLE.equals(providerProbeStatus)) return "blocked";
        if (DEGRADED.equals(adapterStatus) || UNKNOWN.equals(adapterStatus)
                || DEGRADED.equals(providerProbeStatus) || UNAVAILABLE.equals(providerProbeStatus)
                || UNKNOWN.equals(providerProbeStatus)) return "degraded";
        return READY;
    }
}
