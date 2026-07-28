package com.pip.studio.module.inspiration.service.collect;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotConfiguredEndpointResolver;
import com.pip.studio.module.external.hotspot.HotspotOfflineReplayEngine;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFailureReplayDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * 热点失败证据离线回放服务，负责解密固定证据后调用无网络解析引擎。
 */
@Service
@RequiredArgsConstructor
public class HotspotFailureReplayService {

    private final HotspotFailureEvidenceService evidenceService;
    private final HotspotOfflineReplayEngine replayEngine;
    private final TbInspirationCollectRecordMapper collectRecordMapper;
    private final TbInspirationChannelMapper channelMapper;

    /**
     * 按对象存储证据 Key 执行完全离线回放。
     *
     * @param storageKey 数据库存储的失败证据 Key
     * @param request    回放配置，payloadBytes 字段会被证据内容覆盖
     * @return 离线回放结果
     */
    public HotspotOfflineReplayEngine.ReplayResult replayEvidence(
            String storageKey,
            HotspotOfflineReplayEngine.ReplayRequest request
    ) {
        byte[] payload = evidenceService.readDecryptedEvidence(storageKey);
        HotspotOfflineReplayEngine.ReplayRequest safeRequest = request == null
                ? new HotspotOfflineReplayEngine.ReplayRequest(
                "",
                HotspotOfflineReplayEngine.PARSER_CURRENT,
                "",
                "",
                "",
                "",
                "",
                "{}",
                "",
                "UTC",
                30,
                payload
        )
                : new HotspotOfflineReplayEngine.ReplayRequest(
                request.collectMode(),
                request.parserVersion(),
                request.adapterCode(),
                request.sourceKey(),
                request.sourceName(),
                request.endpointUrl(),
                request.homeUrl(),
                request.rawConfigJson(),
                request.contentType(),
                request.sourceTimezone(),
                request.limit(),
                payload
        );
        return replayEngine.replay(safeRequest);
    }

    /**
     * 按采集记录执行完全离线回放。服务只读取记录中保存的证据和执行快照，不访问外部网络。
     *
     * @param collectRecordId 采集记录 ID
     * @param parserVersion   解析器版本
     * @return 离线回放结果
     */
    public HotspotFailureReplayDTO replayCollectRecord(
            Long collectRecordId,
            String parserVersion
    ) {
        if (collectRecordId == null || collectRecordId <= 0L) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbInspirationCollectRecord record = collectRecordMapper.selectById(collectRecordId);
        if (record == null || record.getChannelId() == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        TbInspirationChannel channel = channelMapper.selectById(record.getChannelId());
        if (channel == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        JsonNode evidence = JsonPayloads.parseJson(record.getDiagnosticJson()).path("failureEvidence");
        String storageKey = JsonPayloads.text(evidence.path("storageKey").asText(""));
        if (storageKey.isBlank()) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND, "当前采集记录没有可回放的失败证据");
        }
        JsonNode snapshot = JsonPayloads.parseJson(record.getExecutionSnapshotJson());
        JsonNode snapshotConfig = snapshot.path("channel").path("config");
        JsonNode config = snapshotConfig.isObject()
                ? snapshotConfig
                : JsonPayloads.parseJson(channel.getConfigJson());
        String rawConfigJson = JsonPayloads.toJsonString(config);
        String collectMode = firstNotBlank(record.getCollectMode(), channel.getCollectMode())
                .toLowerCase(Locale.ROOT);
        HotspotOfflineReplayEngine.ReplayResult replayResult = replayEvidence(
                storageKey,
                new HotspotOfflineReplayEngine.ReplayRequest(
                        collectMode,
                        firstNotBlank(parserVersion, HotspotOfflineReplayEngine.PARSER_CURRENT),
                        firstNotBlank(record.getAdapterCode(), channel.getAdapterCode()),
                        channel.getChannelKey(),
                        channel.getChannelName(),
                        endpointUrl(collectMode, config, channel),
                        firstNotBlank(channel.getHomeUrl(), channel.getSourceUrl()),
                        rawConfigJson,
                        evidence.path("contentType").asText(""),
                        sourceTimezone(config, channel),
                        sourceTopN(config),
                        new byte[0]
                )
        );
        List<String> sampleTitles = replayResult.items().stream()
                .map(item -> JsonPayloads.text(item == null ? "" : item.title()))
                .filter(title -> !title.isBlank())
                .limit(10)
                .toList();
        return HotspotFailureReplayDTO.builder()
                .collectRecordId(record.getId())
                .channelKey(JsonPayloads.text(channel.getChannelKey()))
                .collectMode(replayResult.collectMode())
                .parserVersion(replayResult.parserVersion())
                .success(replayResult.success())
                .itemCount(replayResult.items().size())
                .sampleTitles(sampleTitles)
                .diagnosticJson(replayResult.diagnosticJson())
                .errorCode(replayResult.errorCode())
                .errorMessage(replayResult.errorMessage())
                .networkAccessed(replayResult.networkAccessed())
                .build();
    }

    private String endpointUrl(
            String collectMode,
            JsonNode config,
            TbInspirationChannel channel
    ) {
        String fallback = firstNotBlank(channel.getSourceUrl(), channel.getHomeUrl());
        return switch (JsonPayloads.text(collectMode).toLowerCase(Locale.ROOT)) {
            case "rss" -> HotspotConfiguredEndpointResolver.resolveFeedEndpointUrl(config, fallback);
            case "json" -> firstNotBlank(
                    HotspotConfiguredEndpointResolver.resolveJsonEndpointUrl(config),
                    fallback
            );
            case "html" -> firstNotBlank(
                    HotspotConfiguredEndpointResolver.resolveHtmlEndpointUrl(config),
                    fallback
            );
            default -> firstNotBlank(
                    HotspotConfiguredEndpointResolver.resolveAnyConfiguredEndpointUrl(config),
                    fallback
            );
        };
    }

    private String sourceTimezone(JsonNode config, TbInspirationChannel channel) {
        JsonNode overrides = config.path("channelOverrides");
        return firstNotBlank(
                channel.getTimezoneOverride(),
                JsonPayloads.textField(overrides, "sourceTimezone"),
                JsonPayloads.textField(overrides, "timezone"),
                JsonPayloads.textField(config, "sourceTimezone"),
                "UTC"
        );
    }

    private int sourceTopN(JsonNode config) {
        int configured = config.path("sourceTopN").asInt(config.path("topN").asInt(30));
        return Math.max(1, Math.min(configured, 100));
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = JsonPayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }
}
