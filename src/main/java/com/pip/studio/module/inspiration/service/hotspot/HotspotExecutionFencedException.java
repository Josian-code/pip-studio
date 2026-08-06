package com.pip.studio.module.inspiration.service.hotspot;

/**
 * 当前热点采集执行令牌已被新领取覆盖，旧 Worker 必须停止提交事实。
 */
public class HotspotExecutionFencedException extends RuntimeException {

    public HotspotExecutionFencedException(Long jobId) {
        super("热点采集执行令牌已失效，jobId=" + jobId);
    }
}
