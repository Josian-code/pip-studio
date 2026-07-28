package com.pip.studio.module.inspiration.service.identity;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * 热点条目身份解析服务，统一处理 itemId、hotspotKey、channelKey + url 和 url 入口。
 */
@Service
public class HotspotItemIdentityService {

    private final TbHotspotItemMapper itemMapper;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final TbInspirationChannelMapper channelMapper;

    @Autowired
    public HotspotItemIdentityService(
            TbHotspotItemMapper itemMapper,
            TbInspirationChannelItemMapper channelItemMapper,
            TbInspirationChannelMapper channelMapper
    ) {
        this.itemMapper = itemMapper;
        this.channelItemMapper = channelItemMapper;
        this.channelMapper = channelMapper;
    }

    public HotspotItemIdentityService(TbHotspotItemMapper itemMapper, TbInspirationChannelItemMapper channelItemMapper) {
        this(itemMapper, channelItemMapper, null);
    }

    /**
     * 根据多种业务入口解析热点条目。该方法只读轻量索引和来源引用，不触发外部采集或写库。
     *
     * @param itemId     热点条目 ID
     * @param hotspotKey 热点稳定 key
     * @param channelKey 渠道 key
     * @param url        原文 URL
     * @return 解析到的热点条目；没有任何有效入口或未命中时返回空
     */
    public Optional<TbHotspotItem> resolveOptional(Long itemId, String hotspotKey, String channelKey, String url) {
        TbHotspotItem byItemId = resolveByItemId(itemId);
        if (byItemId != null) {
            return Optional.of(byItemId);
        }
        TbHotspotItem byHotspotKey = resolveByHotspotKey(hotspotKey);
        if (byHotspotKey != null) {
            return Optional.of(byHotspotKey);
        }
        TbHotspotItem byChannelUrl = resolveByChannelUrl(channelKey, url);
        if (byChannelUrl != null) {
            return Optional.of(byChannelUrl);
        }
        TbHotspotItem byUrl = resolveByUrl(url);
        return Optional.ofNullable(byUrl);
    }

    /**
     * 根据多种业务入口解析并要求热点条目存在。该方法只读轻量索引和来源引用，不触发外部采集或写库。
     *
     * @param itemId     热点条目 ID
     * @param hotspotKey 热点稳定 key
     * @param channelKey 渠道 key
     * @param url        原文 URL
     * @return 解析到的热点条目
     */
    public TbHotspotItem resolveRequired(Long itemId, String hotspotKey, String channelKey, String url) {
        return resolveOptional(itemId, hotspotKey, channelKey, url)
                .orElseThrow(() -> new BusinessException(Code.HOTSPOT_NOT_FOUND));
    }

    /**
     * 判断请求是否携带了需要绑定公共热点条目的身份字段。
     *
     * @param itemId     热点条目 ID
     * @param hotspotKey 热点稳定 key
     * @param channelKey 渠道 key
     * @return 是否携带公共热点身份
     */
    public boolean hasHotspotIdentity(Long itemId, String hotspotKey, String channelKey) {
        return (itemId != null && itemId > 0) || !clean(hotspotKey).isBlank() || !clean(channelKey).isBlank();
    }

    private TbHotspotItem resolveByItemId(Long itemId) {
        if (itemId == null || itemId <= 0) {
            return null;
        }
        return itemMapper.selectById(itemId);
    }

    private TbHotspotItem resolveByHotspotKey(String hotspotKey) {
        String key = clean(hotspotKey);
        if (key.isBlank()) {
            return null;
        }
        TbHotspotItem byHotspotKey = firstItem(new LambdaQueryWrapper<TbHotspotItem>()
                .eq(TbHotspotItem::getHotspotKey, key)
                .orderByDesc(TbHotspotItem::getLastSeenTime)
                .orderByDesc(TbHotspotItem::getId)
                .last("limit 1"));
        if (byHotspotKey != null) {
            return byHotspotKey;
        }
        return firstItem(new LambdaQueryWrapper<TbHotspotItem>()
                .eq(TbHotspotItem::getItemFingerprint, key)
                .orderByDesc(TbHotspotItem::getLastSeenTime)
                .orderByDesc(TbHotspotItem::getId)
                .last("limit 1"));
    }

    private TbHotspotItem resolveByChannelUrl(String channelKey, String url) {
        channelKey = clean(channelKey);
        String targetUrl = clean(url);
        if (channelKey.isBlank() || targetUrl.isBlank()) {
            return null;
        }
        return itemByChannelItem(firstChannelItem(urlQuery(channelKey, targetUrl)));
    }

    private TbHotspotItem resolveByUrl(String url) {
        String targetUrl = clean(url);
        if (targetUrl.isBlank()) {
            return null;
        }
        return itemByChannelItem(firstChannelItem(urlQuery("", targetUrl)));
    }

    private TbHotspotItem firstItem(LambdaQueryWrapper<TbHotspotItem> query) {
        List<TbHotspotItem> rows = itemMapper.selectList(query);
        return rows == null || rows.isEmpty() ? null : rows.getFirst();
    }

    private LambdaQueryWrapper<TbInspirationChannelItem> urlQuery(String channelKey, String url) {
        String canonicalHash = sha256(url);
        LambdaQueryWrapper<TbInspirationChannelItem> query = new LambdaQueryWrapper<TbInspirationChannelItem>()
                .orderByDesc(TbInspirationChannelItem::getLastSeenTime)
                .orderByDesc(TbInspirationChannelItem::getId)
                .last("limit 1");
        if (!channelKey.isBlank()) {
            Long channelId = channelId(channelKey);
            if (channelId == null) {
                query.eq(TbInspirationChannelItem::getChannelId, -1L);
            } else {
                query.eq(TbInspirationChannelItem::getChannelId, channelId);
            }
        }
        query.and(item -> item.eq(TbInspirationChannelItem::getCanonicalUrlHash, canonicalHash)
                .or().eq(TbInspirationChannelItem::getCanonicalUrl, url)
                .or().eq(TbInspirationChannelItem::getSourceUrl, url));
        return query;
    }

    private Long channelId(String channelKey) {
        if (channelMapper == null) {
            return null;
        }
        List<TbInspirationChannel> rows = channelMapper.selectList(new LambdaQueryWrapper<TbInspirationChannel>()
                .eq(TbInspirationChannel::getChannelKey, channelKey)
                .orderByDesc(TbInspirationChannel::getId)
                .last("limit 1"));
        return rows == null || rows.isEmpty() ? null : rows.getFirst().getId();
    }

    private TbInspirationChannelItem firstChannelItem(LambdaQueryWrapper<TbInspirationChannelItem> query) {
        if (channelItemMapper == null) {
            return null;
        }
        List<TbInspirationChannelItem> rows = channelItemMapper.selectList(query);
        return rows == null || rows.isEmpty() ? null : rows.getFirst();
    }

    private TbHotspotItem itemByChannelItem(TbInspirationChannelItem channelItem) {
        if (channelItem == null || channelItem.getId() == null) {
            return null;
        }
        TbHotspotItem primary = firstItem(new LambdaQueryWrapper<TbHotspotItem>()
                .eq(TbHotspotItem::getPrimaryChannelItemId, channelItem.getId())
                .orderByDesc(TbHotspotItem::getLastSeenTime)
                .orderByDesc(TbHotspotItem::getId)
                .last("limit 1"));
        if (primary != null) {
            return primary;
        }
        return itemMapper.selectLatestBySourceChannelItemId(channelItem.getId());
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(clean(value).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable", exception);
        }
    }
}
