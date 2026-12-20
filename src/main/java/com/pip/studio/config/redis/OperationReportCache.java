package com.pip.studio.config.redis;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** 多实例共享报表预览。仅接受归一化数据和预览摘要，不保留用户原始文件。 */
@Component
@RequiredArgsConstructor
public class OperationReportCache {
    private final ObjectProvider<RedissonClient> clients;

    /** 核对预览时使用短期缓存。 */
    public void put(long workspace, long operator, long account, String digest, String json) {
        bucket(workspace, operator, account, digest).set(json, Duration.ofMinutes(30));
    }

    /** 读取调用者对应的预览。已确认任务保留一天，供重复确认与崩溃恢复。 */
    public String read(long workspace, long operator, long account, String digest, boolean confirmed) {
        var bucket = bucket(workspace, operator, account, digest);
        return confirmed ? bucket.getAndExpire(Duration.ofHours(24)) : bucket.get();
    }

    private RBucket<String> bucket(long workspace, long operator, long account, String digest) {
        var client = clients.getIfAvailable();
        if (client == null) throw new BusinessException(Code.SERVER_CONNECT_FAIL, "报表导入暂不可用");
        return client.getBucket(RedisConstant.OPERATION_REPORT + workspace + ":" + operator + ":" + account
                + ":" + digest, StringCodec.INSTANCE);
    }
}
