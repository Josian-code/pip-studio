package com.pip.studio.config.redis;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RedissonClient;
import org.redisson.codec.TypedJsonJacksonCodec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

/** 只供单个媒体使用的短期共享凭证，不能替代登录 Token 或当前权限检查。 */
@Component
@RequiredArgsConstructor
public class MediaPlaybackTicketCache {
    /** 固定有效期，不因 Range 请求续期，单位为分钟。 */
    public static final Duration TTL = Duration.ofMinutes(30);
    /** 显式类型编解码，避免默认多态 Codec 丢失 Java record 的类型信息。 */
    static final TypedJsonJacksonCodec CODEC = new TypedJsonJacksonCodec(Grant.class);
    private final ObjectProvider<RedissonClient> clients;

    /**
     * 保存单媒体授权定位信息，生成无法枚举的凭证；不保存登录 Token、源地址或媒体字节。
     * @param grant 空间、操作者、条目和媒体标识
     * @return 临时播放凭证
     */
    public String issue(Grant grant) {
        String ticket = UUID.randomUUID().toString();
        redis().<Grant>getBucket(RedisConstant.INSPIRATION_MEDIA_TICKET + ticket, CODEC).set(grant, TTL);
        return ticket;
    }

    /**
     * 读取未过期的授权定位信息，不延长有效期。
     * @param ticket 临时播放凭证
     * @return 凭证范围；无效或过期时拒绝
     */
    public Grant require(String ticket) {
        if (ticket == null || !ticket.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        Grant grant = redis().<Grant>getBucket(RedisConstant.INSPIRATION_MEDIA_TICKET + ticket, CODEC).get();
        if (grant == null) throw new BusinessException(Code.ACCESS_DENIED);
        return grant;
    }

    private RedissonClient redis() {
        var client = clients.getIfAvailable();
        if (client == null) throw new BusinessException(Code.SHARED_TOKEN_CACHE_UNAVAILABLE);
        return client;
    }

    /** 单媒体授权定位；每次使用仍需核对当前成员和条目可读性。 */
    public record Grant(Long workspaceId, Long operatorUserId, Long itemId, String mediaKey) { }
}
