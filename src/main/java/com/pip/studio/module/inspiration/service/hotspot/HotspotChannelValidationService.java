package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotFetchEvidenceException;
import com.pip.studio.module.external.hotspot.HotspotUpstreamRateLimitException;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceValidationResult;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.function.BooleanSupplier;

/**
 * 单渠道只读联网验证服务。
 *
 * <p>验证只访问来源并运行现有解析链，不创建采集记录、不写入渠道事实、归一化热点、
 * 权威快照或趋势记录。</p>
 */
@Service
public class HotspotChannelValidationService {

    private final HotspotChannelConfigGuard channelConfigGuard;
    private final HotspotChannelFetchService channelFetchService;
    private final HotspotCollectStageExecutor stageExecutor;
    private Clock clock;

    public HotspotChannelValidationService(
            HotspotChannelConfigGuard channelConfigGuard,
            HotspotChannelFetchService channelFetchService,
            HotspotCollectStageExecutor stageExecutor,
            Clock clock
    ) {
        this.channelConfigGuard = channelConfigGuard;
        this.channelFetchService = channelFetchService;
        this.stageExecutor = stageExecutor;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public HotspotSourceValidationResult validate(
            TbInspirationChannel channel,
            BooleanSupplier cancellationChecker
    ) {
        return validate(channel, cancellationChecker, false);
    }

    HotspotSourceValidationResult validate(
            TbInspirationChannel channel, BooleanSupplier cancellationChecker, boolean adminInspection
    ) {
        String safeChannelKey = channelKey(channel);
        String safeChannelName = channelLabel(channel);
        BooleanSupplier safeChecker = safeCancellationChecker(cancellationChecker);
        if (!"executable_channel".equals(clean(channel == null ? "" : channel.getEntryType()))) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    "当前渠道是参数模板或非可执行目录项，不能直接联网验证",
                    String.valueOf(Code.INSP_STATE_NOT_ALLOWED.getCode()),
                    "entry_not_executable"
            );
        }
        if (!adminInspection && "blocked".equals(clean(channel == null ? "" : channel.getComplianceStatus()))) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    "当前渠道被合规状态阻断，不能联网验证",
                    String.valueOf(Code.HOTSPOT_SOURCE_RESTRICTED.getCode()),
                    "compliance_blocked"
            );
        }
        if (safeChecker.getAsBoolean()) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    "联网验证在执行前被取消",
                    "canceled",
                    "canceled"
            );
        }
        try {
            channelConfigGuard.validateRawConfigJson(channel.getConfigJson());
            HotspotFetchResult result = stageExecutor.executeFetch(() -> channelFetchService.fetch(channel));
            if (safeChecker.getAsBoolean()) {
                return validationFailure(
                        safeChannelKey,
                        safeChannelName,
                        "联网验证在抓取完成后被取消",
                        "canceled",
                        "canceled"
                );
            }
            if (result == null) {
                return validationFailure(
                        safeChannelKey,
                        safeChannelName,
                        "来源未返回验证结果",
                        String.valueOf(Code.INSP_EXTERNAL_VALIDATION_FAILED.getCode()),
                        "empty_result"
                );
            }
            boolean valid = result.statusCode() >= 200
                    && result.statusCode() < 400
                    && result.errorCode().isBlank()
                    && !result.partial();
            String message = valid
                    ? "来源访问和解析验证通过，未写入当前渠道事实。"
                    : firstNotBlank(result.errorMessage(), "来源返回部分结果或解析诊断未通过");
            return new HotspotSourceValidationResult(
                    safeChannelKey,
                    safeChannelName,
                    valid,
                    message,
                    result.statusCode(),
                    result.items().size(),
                    result.partial(),
                    result.retryable(),
                    result.blockedStage(),
                    result.errorCode(),
                    result.errorMessage(),
                    result.rawPayloadDigest(),
                    result.diagnosticJson(),
                    result.fieldCoverageJson(),
                    result.payloadBytes(),
                    result.durationMillis(),
                    result.fetchedAt()
            );
        } catch (HotspotFetchEvidenceException ex) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    safeValidationMessage(ex.getMessage()),
                    String.valueOf(ex.codeInt()),
                    "fetch"
            ).withStatusCode(ex.statusCode());
        } catch (HotspotUpstreamRateLimitException ex) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    safeValidationMessage(ex.getMessage()),
                    String.valueOf(Code.HOTSPOT_RATE_LIMITED.getCode()),
                    "rate_limit"
            ).withStatusCode(ex.statusCode());
        } catch (BusinessException ex) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    safeValidationMessage(ex.getMessage()),
                    String.valueOf(ex.getCodeInt()),
                    "validation"
            );
        } catch (RuntimeException ex) {
            return validationFailure(
                    safeChannelKey,
                    safeChannelName,
                    safeValidationMessage(ex.getMessage()),
                    String.valueOf(Code.INSP_EXTERNAL_VALIDATION_FAILED.getCode()),
                    "validation"
            );
        }
    }

    /** 对待保存草稿执行同一采集链路，只返回样例，不写入采集事实。 */
    public HotspotFetchResult preview(TbInspirationChannel channel) {
        if (channel == null || !"executable_channel".equals(channel.getEntryType())
                || "blocked".equals(channel.getComplianceStatus())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED);
        }
        channelConfigGuard.validateRawConfigJson(channel.getConfigJson());
        return stageExecutor.executeFetch(() -> channelFetchService.fetch(channel));
    }

    private HotspotSourceValidationResult validationFailure(
            String channelKey,
            String channelName,
            String message,
            String errorCode,
            String blockedStage
    ) {
        return new HotspotSourceValidationResult(
                channelKey,
                channelName,
                false,
                message,
                0,
                0,
                false,
                false,
                blockedStage,
                errorCode,
                message,
                "",
                "{}",
                "{}",
                0L,
                0L,
                Instant.now(clock).toString()
        );
    }

    private BooleanSupplier safeCancellationChecker(BooleanSupplier checker) {
        if (checker == null) {
            return () -> false;
        }
        return () -> {
            try {
                return checker.getAsBoolean();
            } catch (Exception ignored) {
                return true;
            }
        };
    }

    private String safeValidationMessage(String message) {
        String text = clean(message);
        if (text.isBlank()) {
            return Code.INSP_EXTERNAL_VALIDATION_FAILED.getMessage();
        }
        return text.length() > 500 ? text.substring(0, 500) : text;
    }

    private String channelLabel(TbInspirationChannel channel) {
        String name = clean(channel == null ? "" : channel.getChannelName());
        return name.isBlank() ? channelKey(channel) : name;
    }

    private String channelKey(TbInspirationChannel channel) {
        return clean(channel == null ? "" : channel.getChannelKey());
    }

    private String firstNotBlank(String... values) {
        for (String value : values) {
            String text = clean(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
