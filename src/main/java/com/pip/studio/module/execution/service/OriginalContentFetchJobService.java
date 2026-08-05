package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.inspiration.model.vo.InspirationContentStatusVO;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 原文补齐 Job Worker，与第一层热点采集 Worker 隔离。
 */
@Service
@RequiredArgsConstructor
public class OriginalContentFetchJobService implements JobQueueTaskHandler {

    private static final String WORKER_ID = "original-content-fetch-worker";

    private final JobCenterService jobCenterService;
    private final JobService jobService;
    private final OriginalContentFetchService fetchService;

    @Override
    public List<String> supportedTaskTypes() {
        return List.of(HotspotJobTypeEnum.ORIGINAL_CONTENT_FETCH.getValue());
    }

    @Override
    public boolean handleQueuedJob(Long taskId) {
        TbJob task = jobCenterService.claimQueuedJobById(
                taskId,
                supportedTaskTypes(),
                WORKER_ID,
                "正在补齐原文",
                60,
                true
        );
        if (task == null) {
            return false;
        }
        JsonNode input = JobPayloads.parseJsonNode(task.getInputJson());
        Long itemId = longValue(input.path("item_id"));
        Long hotspotItemId = longValue(input.path("hotspot_item_id"));
        String fingerprint = input.path("content_fingerprint").asText("").trim();
        try {
            InspirationContentStatusVO result = fetchService.executeFetch(
                    itemId,
                    fingerprint,
                    task.getId(),
                    hotspotItemId
            );
            ObjectNode output = JobPayloads.objectNode();
            output.put("channelItemId", itemId == null ? 0L : itemId);
            output.put("contentStatus", result == null ? "failed" : result.getContentStatus());
            output.put("contentSource", result == null ? "" : result.getContentSource());
            output.put("contentQuality", result == null || result.getContentQuality() == null
                    ? 0D
                    : result.getContentQuality().doubleValue());
            jobService.finishJobRef(task.getId(), "succeeded", output, "原文补齐完成");
        } catch (Exception ex) {
            ObjectNode output = JobPayloads.objectNode();
            output.put("channelItemId", itemId == null ? 0L : itemId);
            output.put("contentStatus", "failed");
            output.put("errorMessage", ex.getMessage() == null ? "" : ex.getMessage());
            jobService.finishJobRef(task.getId(), "failed", output, "原文补齐失败");
        }
        return true;
    }

    private Long longValue(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        try {
            return value.isNumber() ? value.asLong() : Long.parseLong(value.asText());
        } catch (Exception ignored) {
            return null;
        }
    }
}
