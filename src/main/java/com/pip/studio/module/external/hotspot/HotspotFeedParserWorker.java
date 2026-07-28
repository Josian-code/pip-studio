package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;

import java.util.List;

/**
 * 受控 Feed 兼容解析 Worker 契约。实现只能消费调用方传入的字节，禁止自行访问来源网络。
 */
public interface HotspotFeedParserWorker {

    /**
     * Worker 当前是否具备可调用配置。
     *
     * @return true 表示可以提交解析请求
     */
    boolean available();

    /**
     * 使用隔离 Worker 解析固定 Feed 字节。
     *
     * @param request 解析请求
     * @return 标准化条目和 Worker 诊断
     */
    WorkerParseResult parse(WorkerParseRequest request);

    /**
     * Worker 解析请求。
     *
     * @param sourceKey   来源稳定键
     * @param sourceName  来源名称
     * @param homeUrl     来源主页，只用于相对 URL 归一
     * @param endpointUrl Feed 地址，只用于相对 URL 归一
     * @param contentType 原始响应 Content-Type
     * @param limit       条目数上限；小于等于 0 表示完整保留当前响应中的所有条目
     * @param payload     已由核心 HTTP Runtime 获取的 Feed 字节
     */
    record WorkerParseRequest(
            String sourceKey,
            String sourceName,
            String homeUrl,
            String endpointUrl,
            String contentType,
            int limit,
            byte[] payload
    ) {

        public WorkerParseRequest {
            sourceKey = JsonPayloads.text(sourceKey);
            sourceName = JsonPayloads.text(sourceName);
            homeUrl = JsonPayloads.text(homeUrl);
            endpointUrl = JsonPayloads.text(endpointUrl);
            contentType = JsonPayloads.text(contentType);
            limit = Math.max(0, limit);
            payload = payload == null ? new byte[0] : payload.clone();
        }

        @Override
        public byte[] payload() {
            return payload.clone();
        }
    }

    /**
     * Worker 解析结果。
     *
     * @param engineVersion Feedparser 版本
     * @param workerVersion Worker 协议实现版本
     * @param items         标准化条目
     * @param diagnosticJson 非业务诊断 JSON
     */
    record WorkerParseResult(
            String engineVersion,
            String workerVersion,
            List<HotspotFetchedItem> items,
            String diagnosticJson
    ) {

        public WorkerParseResult {
            engineVersion = JsonPayloads.blankDefault(engineVersion, "unknown");
            workerVersion = JsonPayloads.blankDefault(workerVersion, "unknown");
            items = items == null ? List.of() : List.copyOf(items);
            diagnosticJson = JsonPayloads.blankDefault(diagnosticJson, "{}");
        }
    }
}
