package com.pip.studio.module.inspiration.service.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static com.pip.studio.common.enums.ChannelRecoveryStatusEnum.*;

/**
 * 有限自愈、运营修复、IT 升级和恢复观察的统一状态策略。
 * 不改运营启停、合规、目录、订阅关系或来源配置。
 */
@Component
public class HotspotChannelRecoveryPolicy {
    /** 首次失败后的四次默认重试间隔，单位秒。 */
    public static final List<Integer> DEFAULT_DELAYS = List.of(60, 300, 900, 3600);
    /** 防止错误配置导致无界重试。 */
    private static final int MAX_RETRIES = 8;
    /** 单次可配置退避上限，单位秒。 */
    private static final int MAX_DELAY_SECONDS = 86_400;
    /** 正向错峰比例，绝不提前于上游 Retry-After。 */
    private static final int JITTER_PERCENT = 10;
    private InspirationNewsConfigService configService;

    @Autowired
    public void setConfigService(InspirationNewsConfigService configService) {
        this.configService = configService;
    }

    /** 读取已发布 collection.channelRecovery 策略，非法配置整体回退默认值。 */
    public List<Integer> retryDelays() {
        if (configService == null) return DEFAULT_DELAYS;
        var profile = configService.currentPublishedProfile("collection");
        JsonNode values = com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy
                .effective("collection", JsonPayloads.parseJson(profile == null ? "{}" : profile.getConfigJson()))
                .path("channelRecovery").path("retryDelaysSeconds");
        if (!values.isArray() || values.isEmpty() || values.size() > MAX_RETRIES) return DEFAULT_DELAYS;
        List<Integer> delays = new ArrayList<>();
        for (JsonNode value : values) {
            if (!value.isIntegralNumber() || value.asLong() < 1 || value.asLong() > MAX_DELAY_SECONDS) {
                return DEFAULT_DELAYS;
            }
            delays.add(value.intValue());
        }
        return List.copyOf(delays);
    }

    /** 登记实际采集失败并返回退避秒数；排队、取消、并发限流不调用此方法。 */
    public int failed(TbInspirationChannel channel, TbInspirationCollectRecord run,
                      LocalDateTime now, int retryAfterSeconds) {
        JsonNode frozen = JsonPayloads.parseJson(run.getExecutionSnapshotJson())
                .path("profiles").path("collection").path("config");
        List<Integer> delays = new ArrayList<>();
        if (frozen.has("channelRecovery")) {
            com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy.effective("collection", frozen)
                    .path("channelRecovery").path("retryDelaysSeconds").forEach(value -> delays.add(value.asInt()));
        } else {
            delays.addAll(retryDelays());
        }
        return failed(channel, run, now, retryAfterSeconds, delays);
    }

    int failed(TbInspirationChannel channel, TbInspirationCollectRecord run,
               LocalDateTime now, int retryAfterSeconds, List<Integer> delays) {
        if (HEALTHY.getValue().equals(channel.getRecoveryStatus())
                || channel.getRecoveryIncidentId() == null || channel.getRecoveryIncidentId().isBlank()) {
            if (HEALTHY.getValue().equals(channel.getRecoveryStatus())) {
                channel.setRecoveryRepairJobId(null);
                channel.setRecoveryRepairConfigHash(null);
            }
            channel.setRecoveryIncidentId(UUID.randomUUID().toString());
            channel.setRecoveryStartedTime(now);
            channel.setRecoveryFailureCount(0);
        }
        int failures = (int) Math.min(Integer.MAX_VALUE,
                (long) Math.max(0, Objects.requireNonNullElse(channel.getRecoveryFailureCount(), 0)) + 1);
        channel.setRecoveryFailureCount(failures);
        boolean repair = isRepair(channel, run);
        boolean needsIt = repair || PENDING_IT.getValue().equals(channel.getRecoveryStatus())
                || OBSERVING.getValue().equals(channel.getRecoveryStatus()) && channel.getRecoveryRepairJobId() != null;
        boolean needsOperator = failures > delays.size() || Boolean.TRUE.equals(channel.getManualRequired())
                || "manual".equals(channel.getCollectPolicy())
                || permanentFailure(run);
        channel.setRecoveryStatus(needsIt ? PENDING_IT.getValue()
                : needsOperator ? PENDING_OPERATOR.getValue() : SELF_HEALING.getValue());
        if (needsIt || needsOperator) {
            channel.setManualRequired(true);
            channel.setManualRequiredReason(needsIt ? "recovery_requires_it" : "recovery_exhausted");
            if (channel.getManualRequiredTime() == null) channel.setManualRequiredTime(now);
        }
        int base = Math.max(Math.max(0, retryAfterSeconds), delays.get(Math.min(failures - 1, delays.size() - 1)));
        int jitter = ThreadLocalRandom.current().nextInt(Math.max(1, base / JITTER_PERCENT) + 1);
        return (int) Math.min(Integer.MAX_VALUE, (long) base + jitter);
    }

    /** 完整成功后先观察，再由后续计划采集闭合故障；成功不要求新增条目。 */
    public void succeeded(TbInspirationChannel channel, TbInspirationCollectRecord run) {
        String status = channel.getRecoveryStatus();
        boolean repair = isRepair(channel, run);
        if (repair && !configFingerprint(channel).equals(channel.getRecoveryRepairConfigHash())) return;
        if ((PENDING_OPERATOR.getValue().equals(status) || PENDING_IT.getValue().equals(status)
                || Boolean.TRUE.equals(channel.getManualRequired())) && !repair) return;
        if (!"active".equals(channel.getLifecycleStatus())
                && !("restricted".equals(channel.getLifecycleStatus())
                && Boolean.TRUE.equals(channel.getManualRequired()) && repair)) return;
        if (!"ready".equals(channel.getConfigStatus()) || !"allowed".equals(channel.getComplianceStatus())) return;
        if (Boolean.TRUE.equals(channel.getManualRequired()) && repair) {
            if ("restricted".equals(channel.getLifecycleStatus())) channel.setLifecycleStatus("active");
            channel.setManualRequired(false);
            channel.setManualRequiredReason("none");
            channel.setManualRequiredTime(null);
        }
        if (OBSERVING.getValue().equals(status) && !repair) {
            channel.setRecoveryStatus(HEALTHY.getValue());
            channel.setRecoveryFailureCount(0);
        } else if (repair || SELF_HEALING.getValue().equals(status)) {
            channel.setRecoveryStatus(OBSERVING.getValue());
        }
    }

    /** 只认本轮明确关联的修复 Job，自动调度的 retry 不能冒充人工修复。 */
    public static boolean isRepair(TbInspirationChannel channel, TbInspirationCollectRecord run) {
        return channel.getRecoveryRepairJobId() != null
                && channel.getRecoveryRepairJobId().equals(run.getJobId());
    }

    /** 修复任务绑定执行配置，排队或执行期间改配置必须重新验证，不能用旧任务解封。 */
    public static String configFingerprint(TbInspirationChannel channel) {
        return new HotspotIdentityService().sha256(String.join("\n",
                JsonPayloads.valueOrEmpty(channel.getSourceUrl()),
                JsonPayloads.valueOrEmpty(channel.getConfigJson()),
                JsonPayloads.valueOrEmpty(channel.getCollectMode()),
                JsonPayloads.valueOrEmpty(channel.getAdapterCode()),
                JsonPayloads.valueOrEmpty(channel.getAuthMode()),
                JsonPayloads.valueOrEmpty(channel.getCredentialProfileKey())));
    }

    /** 不包含采集自身会更新的计数和版本，只绑定管理员确认时的配置、治理和归属。 */
    public static String enableFingerprint(TbInspirationChannel channel) {
        var snapshot = JsonPayloads.objectNode();
        snapshot.put("config", configFingerprint(channel));
        snapshot.put("configHash", channel.getConfigHash());
        snapshot.put("scope", channel.getSourceScope());
        snapshot.put("workspaceId", channel.getWorkspaceId());
        snapshot.put("entryType", channel.getEntryType());
        snapshot.put("lifecycle", channel.getLifecycleStatus());
        snapshot.put("compliance", channel.getComplianceStatus());
        snapshot.put("configStatus", channel.getConfigStatus());
        snapshot.put("manualRequired", channel.getManualRequired());
        snapshot.put("manualReason", channel.getManualRequiredReason());
        snapshot.put("collectPolicy", channel.getCollectPolicy());
        snapshot.put("hotlistEnabled", channel.getHotlistEnabled());
        snapshot.put("subscriptionEnabled", channel.getSubscriptionEnabled());
        return new HotspotIdentityService().sha256(snapshot.toString());
    }

    private boolean permanentFailure(TbInspirationCollectRecord run) {
        int http = JsonPayloads.parseJson(run.getDiagnosticJson()).path("statusCode").asInt(0);
        return http == 401 || http == 403 || http == 404 || http == 410
                || String.valueOf(Code.HOTSPOT_SOURCE_RESTRICTED.getCode()).equals(run.getErrorCode());
    }
}
